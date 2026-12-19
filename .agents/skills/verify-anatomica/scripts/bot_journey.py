#!/usr/bin/env python3
"""Plays one life of a simulated player on a real dedicated server and checks every step.

The players come from Saddle (https://github.com/LuckJMG/saddle), a test mod that is pinned below, downloaded on
demand and never part of the build. World, logs and transcript stay in --state-dir. Exit code 0 means every check passed.
"""
import argparse
from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request

ROOT = next(p for p in Path(__file__).resolve().parents if (p / "gradlew").is_file())
sys.path.insert(0, str(ROOT / "scripts"))

from smoke_harness import ensure_private_dir, port_listening, terminate_process_group  # noqa: E402

SADDLE_VERSION = "1.0.0"
SADDLE_SHA256 = "9c3441c96fa54f9f70e6592dbab2f676a209cc7c99be950643704602bf374188"
SADDLE_URL = (f"https://github.com/LuckJMG/saddle/releases/download/v{SADDLE_VERSION}/"
              f"saddle-neoforge-1.21.1-{SADDLE_VERSION}.jar")
PORT = 25568
START_TIMEOUT_S = 300
STOP_TIMEOUT_S = 60
SPAWN_PROTECTION_TICKS = 65
SPAWN = {"x": 0.5, "y": -60, "z": 0.5}
LAB = {"x": 24, "y": -60, "z": 24}
HOTBAR_MENU_SLOT = 36
FEET_MENU_SLOT = 8
SETTLE_TICKS = 30
SHOWN_COMPILE_ERRORS = 5
WATCH_TICKS = 50
WATCH_DISTANCE = 16
OPTIONS = ("onboardAccessibility:false", "pauseOnLostFocus:false", "skipMultiplayerWarning:true", "tutorialStep:none",
           "enableVsync:false", "guiScale:2", "soundCategory_master:0.0", "joinedFirstServer:true")
KNOWN_VANILLA_ERRORS = ("No key layers in MapLike[{}]",)
UUID = r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"

INIT_SCRIPT = """\
allprojects { p -> if (p.path == ':neoforge') p.afterEvaluate {
    ['server', 'client'].each { p.neoForge.runs.named(it) {
        gameDirectory = new File(System.getenv('ANATOMICA_BOT_DIR'))
        systemProperty 'saddle.enabled', 'true'
    } }
    p.neoForge.runs.named('client') {
        programArguments.addAll('--username', 'Viewer', '--width', '1280', '--height', '720')
    }
} }
"""


class JourneyError(RuntimeError):
    """The journey cannot go on."""


@dataclass(frozen=True)
class Body:
    unmodified: bool
    parts: dict[str, str]
    implants: list[str]

    @staticmethod
    def parse(lines: list[str]) -> "Body":
        """Reads the output of /anatomica inspect."""
        parts = next((line for line in lines if line.startswith("Parts (")), None)
        implants = next((line for line in lines if line.startswith("Installed Implants (")), None)
        if parts is None or implants is None:
            raise JourneyError(f"not an inspect output: {lines}")
        entries = (entry.split("=", 1) for entry in parts.split(": ", 1)[1].split(", "))
        return Body("Unmodified: true" in lines, dict(entries), re.findall(rf"\[({UUID})\]", implants))


def verify_jar(jar: Path, sha256: str) -> None:
    actual = hashlib.sha256(jar.read_bytes()).hexdigest()
    if actual != sha256:
        jar.unlink()
        raise JourneyError(f"checksum of {jar.name} is {actual}, expected {sha256}")


def exit_reason(log: Path) -> str:
    """Says why a game process ended before it was ready."""
    # Gradle prints every compiler error twice.
    errors = list(dict.fromkeys(re.findall(r"([^/\s]+\.java:\d+): error: (.+)", log.read_text("utf-8", "replace"))))
    if not errors:
        return f"the game ended before it was ready; see {log}"
    shown = [f"        {place}: {message}" for place, message in errors[:SHOWN_COMPILE_ERRORS]]
    if len(errors) > len(shown):
        shown.append("        ...")
    return "\n".join([f"Anatomica does not compile ({len(errors)} errors); see {log}", *shown])


def log_problems(log: str) -> list[str]:
    return [line for line in log.splitlines()
            if ("/ERROR]" in line or "/FATAL]" in line or re.search(r"\w(Exception|Error)\b", line))
            and not any(known in line for known in KNOWN_VANILLA_ERRORS)]


class Game:
    """One isolated game process, driven over Saddle's loopback bridge."""

    def __init__(self, state_dir: Path, label: str, task: str, game_dir: Path, session: str, transcript: str,
                 env: dict[str, str]):
        self.game_dir = game_dir
        self.log = state_dir / f"{label}.log"
        self.transcript = state_dir / transcript
        self.session_file = game_dir / ".saddle" / session
        self.session_file.unlink(missing_ok=True)
        with open(self.log, "w", encoding="utf-8") as out:
            self.process = subprocess.Popen(
                ["./gradlew", "-I", str(state_dir / "bot.init.gradle"), f":neoforge:{task}", "--console=plain"],
                cwd=ROOT, env={**env, "ANATOMICA_BOT_DIR": str(game_dir)},
                stdin=subprocess.DEVNULL, stdout=out, stderr=subprocess.STDOUT, start_new_session=True)

    def wait_ready(self) -> None:
        deadline = time.monotonic() + START_TIMEOUT_S
        while not self.session_file.is_file():
            if self.process.poll() is not None:
                raise JourneyError(exit_reason(self.log))
            if time.monotonic() > deadline:
                raise JourneyError(f"game not ready within {START_TIMEOUT_S} s; see {self.log}")
            time.sleep(0.2)
        self.session = json.loads(self.session_file.read_text("utf-8"))

    def call(self, tool: str, **args) -> dict:
        request = urllib.request.Request(
            f"http://{self.session['host']}:{self.session['port']}/call",
            json.dumps({"tool": tool, "args": args}).encode(),
            {"Authorization": f"Bearer {self.session['token']}", "Content-Type": "application/json"})
        try:
            with urllib.request.urlopen(request, timeout=45) as reply:
                body = json.load(reply)
        except urllib.error.HTTPError as error:
            body = json.load(error)
        with open(self.transcript, "a", encoding="utf-8") as out:
            out.write(f">>> {tool} {json.dumps(args)}\n{json.dumps(body)}\n\n")
        if not body.get("ok"):
            raise JourneyError(f"{tool} {args} failed: {body.get('error')}")
        return body["result"]

    def ask_to_stop(self) -> None:
        raise NotImplementedError

    def stop(self) -> bool:
        """Returns whether the game exited by itself."""
        if self.process.poll() is None and self.session_file.is_file():
            try:
                self.ask_to_stop()
            except (JourneyError, OSError, AttributeError):
                pass
            try:
                self.process.wait(STOP_TIMEOUT_S)
            except subprocess.TimeoutExpired:
                pass
        clean = self.process.poll() == 0
        terminate_process_group(self.process.pid)
        return clean


class Server(Game):
    def __init__(self, state_dir: Path, label: str, transcript: str = "bot-journey.log"):
        super().__init__(state_dir, label, "runServer", state_dir / "bot-server", "session.json", transcript,
                         dict(os.environ))

        self.viewer: Client | None = None

    def ask_to_stop(self) -> None:
        self.command("stop")

    def show_to(self, viewer: Client) -> None:
        """Lets a person watch through the client. The journey goes on if they close the window."""
        try:
            viewer.join()
        except (JourneyError, OSError):
            if viewer.process.poll() is None:
                raise
            return
        self.viewer = viewer
        for command in ("gamemode spectator Viewer", "gamerule doDaylightCycle false", "time set 6000",
                        'bossbar add anatomica:scene ""', "bossbar set anatomica:scene players Viewer",
                        'bossbar set anatomica:scene name ""'):
            self.command(command)

    def scene(self, text: str, bot: str | None = None) -> None:
        """Tells a watching person what comes next and gives them time to look.

        The camera stays where the person put it, unless the bot is too far away to see.
        """
        if self.viewer is None or self.viewer.process.poll() is not None:
            return
        self.command(f"bossbar set anatomica:scene name {json.dumps(text)}")
        if bot is not None:
            near = f"unless entity @a[name=Viewer,distance=..{WATCH_DISTANCE}] " if self.viewer.placed else ""
            self.viewer.placed = True
            self.command(f"execute at {bot} {near}run tp Viewer ~2 ~1 ~5 facing entity {bot} eyes")
        self.wait(WATCH_TICKS)

    def show_result(self, name: str, passed: bool) -> None:
        if self.viewer is not None and self.session_file.is_file():
            line = {"text": f"{'PASS' if passed else 'FAIL'}  {name}", "color": "green" if passed else "red"}
            self.command(f"tellraw Viewer {json.dumps(line)}")

    def command(self, command: str) -> str:
        return "\n".join(self.call("server.command", command=command)["output"])

    def wait(self, ticks: int) -> None:
        self.call("server.wait_ticks", ticks=ticks)

    def body(self, name: str) -> Body:
        return Body.parse(self.call("server.command", command=f"anatomica inspect {name}")["output"])


def wait_for(what: str, ready, process: subprocess.Popen, timeout_s: int = START_TIMEOUT_S) -> None:
    deadline = time.monotonic() + timeout_s
    while not ready():
        if process.poll() is not None:
            raise JourneyError(f"process ended while waiting for {what}")
        if time.monotonic() > deadline:
            raise JourneyError(f"{what} took longer than {timeout_s} s")
        time.sleep(0.2)


class Client(Game):
    """A real client named Viewer, on the given X display or, without one, in a window on the desktop."""

    def __init__(self, state_dir: Path, label: str, transcript: str, display: str | None = None):
        env = dict(os.environ)
        if display is not None:
            env.pop("WAYLAND_DISPLAY", None)
            env["DISPLAY"] = display
        super().__init__(state_dir, label, "runClient", state_dir / "bot-client", "client-session.json", transcript, env)
        self.state_dir = state_dir
        self.placed = False

    def ask_to_stop(self) -> None:
        self.call("client.quit")

    def join(self) -> None:
        wait_for("a screen to join from",
                 lambda: self.call("client.status")["screen"] in ("TitleScreen", "DisconnectedScreen"), self.process)
        self.call("client.connect", port=PORT)

        def in_world() -> bool:
            status = self.call("client.status")
            return status["inWorld"] and status.get("screen") is None
        wait_for("the client to join", in_world, self.process, 60)

    def shot(self, name: str, settle_ticks: int = SETTLE_TICKS) -> None:
        self.call("client.wait_ticks", ticks=settle_ticks)
        shutil.copy2(self.call("client.screenshot")["path"], self.state_dir / f"{name}.png")
        print(f"SHOT  {name}.png", flush=True)


class Player:
    def __init__(self, server: Server, name: str):
        self.server = server
        self.name = name

    def join(self, **position) -> None:
        self.server.call("player.spawn", name=self.name, gameMode="survival", **position)
        self.server.wait(SPAWN_PROTECTION_TICKS)

    def run(self, command: str) -> str:
        """Runs a command with the player's own permissions and returns the chat and then the command's output."""
        result = self.server.call("player.command", name=self.name, command=command)
        if not result["success"]:
            raise JourneyError(f"{self.name} cannot run '{command}': {result['output']}")
        chat = self.server.call("player.messages", name=self.name, clear=True)["messages"]
        return "\n".join([message["text"] for message in chat] + result["output"])

    def state(self) -> dict:
        return self.server.call("player.state", name=self.name)

    def walk(self, ticks: int) -> float:
        start = self.state()
        self.server.call("player.walk", name=self.name, x=start["x"] + 100, y=start["y"], z=start["z"], maxTicks=ticks)
        return self.server.call("player.wait_action", name=self.name)["x"] - start["x"]

    def eye_height(self) -> float:
        self.server.command(f"execute as {self.name} at @s anchored eyes positioned ^ ^ ^ "
                            "run summon minecraft:marker ~ ~ ~ {Tags:[\"eye\"]}")
        reply = self.server.command("data get entity @e[tag=eye,limit=1] Pos[1]")
        self.server.command("kill @e[tag=eye]")
        return float(reply.rsplit(" ", 1)[1].rstrip("d")) - self.state()["y"]

    def hold(self, item: str) -> None:
        self.server.command(f"item replace entity {self.name} hotbar.0 with {item}")
        self.server.call("player.select_slot", name=self.name, slot=0)

    def eat(self, food: str) -> tuple[int, int, set[str]]:
        """Returns the gained food level, the eaten items and the effects afterwards."""
        self.hold(f"{food} 8")
        before = self.state()["foodLevel"]
        self.server.call("player.use_item", name=self.name, holdTicks=40)
        self.server.wait(45)
        after = self.state()
        return after["foodLevel"] - before, 8 - after["heldItem"]["count"], {e["effect"] for e in after["effects"]}

    def mine_dirt(self) -> dict:
        x, y, z = LAB["x"] + 2, LAB["y"], LAB["z"]
        # Plain dirt may turn into grass while it is mined.
        self.server.command(f"setblock {x} {y} {z} minecraft:coarse_dirt")
        self.server.call("player.break_block", name=self.name, x=x, y=y, z=z, maxTicks=200)
        return self.server.call("player.wait_action", name=self.name)

    def open_gate(self) -> bool:
        x, y, z = LAB["x"], LAB["y"], LAB["z"] + 2
        self.server.command(f"setblock {x} {y} {z} minecraft:air")
        self.server.command(f"setblock {x} {y} {z} minecraft:oak_fence_gate")
        self.server.call("player.interact_block", name=self.name, x=x, y=y, z=z)
        reply = self.server.call("server.command",
                                 command=f"execute if block {x} {y} {z} minecraft:oak_fence_gate[open=true]")
        return reply["success"]

    def sword_damage(self) -> float:
        self.hold("minecraft:iron_sword")
        self.server.command(f"summon minecraft:iron_golem {LAB['x'] - 2} {LAB['y']} {LAB['z']} "
                            "{NoAI:1b,Silent:1b,UUID:[I;0,0,0,1]}")
        self.server.wait(25)
        hit = self.server.call("player.attack_entity", name=self.name, uuid="00000000-0000-0000-0000-000000000001")
        self.server.command("kill @e[type=minecraft:iron_golem]")
        self.server.wait(25)
        return hit["targetMaxHealth"] - hit["targetHealth"]

    def wear_boots(self) -> bool:
        """Puts boots on by clicking in the inventory and returns whether they stay on."""
        self.hold("minecraft:iron_boots")
        for slot in (HOTBAR_MENU_SLOT, FEET_MENU_SLOT):
            self.server.call("container.click", name=self.name, slot=slot)
        self.server.wait(3)
        slots = self.server.call("container.state", name=self.name)["slots"]
        boots = [s["slot"] for s in slots if s["item"] == "minecraft:iron_boots"]
        self.server.command(f"clear {self.name} minecraft:iron_boots")
        if len(boots) != 1:
            raise JourneyError(f"the boots are in the slots {boots}")
        return boots == [FEET_MENU_SLOT]


class Checks:
    def __init__(self) -> None:
        self.failed = 0
        self.server: Server | None = None

    def __call__(self, name: str, passed: bool, seen: object) -> None:
        self.failed += not passed
        print(f"{'PASS' if passed else 'FAIL'}  {name}" + ("" if passed else f"\n      saw: {seen}"), flush=True)
        if self.server is not None:
            self.server.show_result(name, passed)


def first_boot(server: Server, check: Checks) -> str:
    """Returns the instance id of the implant that ends in the corpse."""
    server.command("gamerule doMobSpawning false")
    server.command("gamerule keepInventory false")
    one, two = Player(server, "Bot1"), Player(server, "Bot2")
    one.join(**SPAWN)

    server.scene("Without permission /anatomica set is refused", "Bot1")
    denied = server.call("player.command", name="Bot1", command="anatomica set anatomica:left_eye missing")
    body = server.body("Bot1")
    check("a player without permission cannot change the body", not denied["success"] and body.unmodified, (denied, body))
    server.command("op Bot1")

    server.scene("Bot1 gets a cyber arm and loses an eye", "Bot1")
    one.run('anatomica install anatomica_example:cyber_arm "anatomica:right_arm"')
    one.run("anatomica set anatomica:left_eye missing")
    before = server.body("Bot1")
    check("install and set change the body", len(before.implants) == 1
          and before.parts["anatomica:left_eye"] == "missing"
          and before.parts["anatomica:right_arm"].startswith("replaced"), before)
    reply = one.run("anatomica marker add anatomica:permanent part anatomica:heart")
    check("permanent is refused on the heart", "cannot be made permanently missing" in reply, reply)

    server.scene("Overdrive gives Strength", "Bot1")
    one.run('anatomica ability bind g "anatomica_example:cyber_arm" anatomica_example:overdrive')
    activate = 'anatomica ability activate "anatomica_example:cyber_arm" anatomica_example:overdrive'
    reply = one.run(activate)
    effects = one.state()["effects"]
    check("the ability gives Strength", reply.endswith("SUCCESS")
          and any(e["effect"] == "minecraft:strength" for e in effects), (reply, effects))

    server.scene("Relog: the body and the cooldown stay", "Bot1")
    server.call("player.despawn", name="Bot1")
    one.join()
    after = server.body("Bot1")
    check("the body survives a relog", after == before, after)
    reply = one.run(activate)
    check("the cooldown survives a relog", reply.endswith("ON_COOLDOWN"), reply)

    two.join(**{**SPAWN, "x": SPAWN["x"] + 2})
    # Before the join, "op" resolves the name to another UUID.
    server.command("op Bot2")
    server.scene("Bot2 hits Bot1", "Bot1")
    attacked = server.call("player.attack_entity", name="Bot2", uuid=one.state()["uuid"])
    check("a player can hit a changed player", attacked["targetHealth"] < attacked["targetMaxHealth"], attacked)

    server.scene("Walking with legs", "Bot2")
    natural = (two.walk(60), two.eye_height())
    for leg in ("left_leg", "right_leg"):
        two.run(f"anatomica set anatomica:{leg} missing")
    server.wait(5)
    server.scene("Walking without legs", "Bot2")
    legless = (two.walk(60), two.eye_height())
    check("without legs a player is slower and lower", 0 < legless[0] < natural[0] and legless[1] < natural[1],
          f"distance and eye height: natural {natural}, legless {legless}")

    server.scene("Without a heart Bot1 dies after a grace time", "Bot1")
    one.run("anatomica set anatomica:heart missing")
    alive = one.state()["isAlive"]
    waited = 0
    while one.state()["isAlive"] and waited < 1200:
        server.wait(20)
        waited += 20
    check("a missing heart kills after a grace time", alive and not one.state()["isAlive"], f"after {waited} ticks")
    server.scene("The corpse keeps the cyber arm")
    corpses = server.call("world.entity_count")["counts"].get("anatomica:corpse", 0)
    corpse = server.command("data get entity @e[type=anatomica:corpse,limit=1]")
    check("one corpse holds the implant", corpses == 1 and before.implants[0] in corpse
          and 'owner_name: "Bot1"' in corpse, (corpses, corpse))

    server.call("player.respawn", name="Bot1")
    server.wait(5)
    server.scene("Bot1 respawns with a whole body", "Bot1")
    body = server.body("Bot1")
    check("the respawned body is whole, without the implant", body.unmodified and not body.implants, body)
    # Vanilla 1.21.1 can hang in "stop" right after a respawn; the checks of Bot3 take longer than the 40 ticks it needs.
    missing_parts(server, check)
    return before.implants[0]


def missing_parts(server: Server, check: Checks) -> None:
    """Compares what a player can do with and without a part."""
    bot = Player(server, "Bot3")
    bot.join(x=LAB["x"] + 0.5, y=LAB["y"], z=LAB["z"] + 0.5)
    server.command("op Bot3")

    bot.run("anatomica install anatomica_example:secondary_heart")
    server.command("effect give Bot3 minecraft:hunger 3 255 true")
    server.wait(65)
    hungry = bot.state()["foodLevel"]
    server.scene("A second heart: eating also regenerates", "Bot3")
    meal = bot.eat("minecraft:bread")
    check("eating feeds and fires on_eat", hungry < 15 and meal[0] > 0 and meal[1] == 1
          and "minecraft:regeneration" in meal[2], (hungry, meal))
    bot.run("anatomica reset")
    server.command("effect clear Bot3")
    bot.run("anatomica set anatomica:digestion missing")
    server.scene("Without digestion a golden apple only gives its effects", "Bot3")
    meal = bot.eat("minecraft:golden_apple")
    check("without digestion food only gives its effects", meal[0] <= 0 and meal[1] == 1
          and "minecraft:absorption" in meal[2], meal)
    bot.run("anatomica reset")

    gate, mining, damage = handiwork(bot, "With arms")
    for arm in ("left_arm", "right_arm"):
        bot.run(f"anatomica set anatomica:{arm} missing")
    armless_gate, armless_mining, armless_damage = handiwork(bot, "Without arms")
    server.scene("Without arms: try to eat", "Bot3")
    meal = bot.eat("minecraft:golden_apple")
    check("armless players still open gates", gate and armless_gate, (gate, armless_gate))
    check("armless players mine slower", mining["status"] == armless_mining["status"] == "completed"
          and armless_mining["ticks"] > 2 * mining["ticks"], (mining, armless_mining))
    check("an armless hit is a headbutt, not a sword hit", 0 < armless_damage < damage, (damage, armless_damage))
    check("armless players cannot use items", meal[1] == 0, meal)

    bot.run("anatomica reset")
    server.scene("With legs: put boots on", "Bot3")
    boots = bot.wear_boots()
    for leg in ("left_leg", "right_leg"):
        bot.run(f"anatomica set anatomica:{leg} missing")
    server.scene("Without legs: boots do not stay on", "Bot3")
    legless_boots = bot.wear_boots()
    check("boots need legs", boots and not legless_boots, (boots, legless_boots))


def handiwork(bot: Player, label: str) -> tuple[bool, dict, float]:
    bot.server.scene(f"{label}: open a gate", bot.name)
    gate = bot.open_gate()
    bot.server.scene(f"{label}: mine a block", bot.name)
    mining = bot.mine_dirt()
    bot.server.scene(f"{label}: hit with a sword", bot.name)
    return gate, mining, bot.sword_damage()


def second_boot(server: Server, check: Checks, expected: Body, implant: str) -> None:
    two = Player(server, "Bot2")
    two.join()
    server.scene("After a server restart Bot2 still has no legs", "Bot2")
    body = server.body("Bot2")
    check("the body survives a server restart", body == expected, body)
    server.command(f"tp Bot2 {SPAWN['x']} {SPAWN['y']} {SPAWN['z']}")
    server.scene("The corpse is still there", "Bot2")
    corpse = ""
    for _ in range(20):
        corpse = server.command("data get entity @e[type=anatomica:corpse,limit=1]")
        if implant in corpse:
            break
        server.wait(5)
    check("the corpse survives a server restart", implant in corpse, corpse)


def prepare(state_dir: Path) -> None:
    ensure_private_dir(state_dir)
    if port_listening(PORT):
        raise JourneyError(f"TCP port {PORT} is already in use")
    game_dir = state_dir / "bot-server"
    shutil.rmtree(game_dir, ignore_errors=True)
    mods = game_dir / "mods"
    mods.mkdir(parents=True)
    (state_dir / "bot-journey.log").unlink(missing_ok=True)
    jar = state_dir / f"saddle-neoforge-1.21.1-{SADDLE_VERSION}.jar"
    if not jar.is_file():
        with urllib.request.urlopen(SADDLE_URL, timeout=60) as reply:
            jar.write_bytes(reply.read())
    verify_jar(jar, SADDLE_SHA256)
    shutil.copy2(jar, mods)
    (state_dir / "bot.init.gradle").write_text(INIT_SCRIPT, "utf-8")
    (game_dir / "eula.txt").write_text("eula=true\n", "utf-8")
    (game_dir / "server.properties").write_text("\n".join([
        "server-ip=127.0.0.1", f"server-port={PORT}", "online-mode=false", "level-type=minecraft\\:flat",
        "generate-structures=false", "spawn-protection=0", "view-distance=6", ""]), "utf-8")


def prepare_client(state_dir: Path, chat: bool) -> None:
    client = state_dir / "bot-client"
    shutil.rmtree(client, ignore_errors=True)
    shutil.copytree(state_dir / "bot-server" / "mods", client / "mods")
    (client / "options.txt").write_text("\n".join((*OPTIONS, f"chatVisibility:{0 if chat else 2}")) + "\n", "utf-8")


def start_client(state_dir: Path, server: Server, label: str, display: str | None = None) -> Client:
    # Two Gradle runs must not compile the same classes at once.
    while "> Task :neoforge:runServer" not in server.log.read_text("utf-8", "replace"):
        if server.process.poll() is not None:
            raise JourneyError(exit_reason(server.log))
        time.sleep(0.2)
    return Client(state_dir, label, server.transcript.name, display)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--state-dir", type=Path, required=True, help="evidence directory outside the repository")
    parser.add_argument("--watch", action="store_true", help="watch in a Minecraft window, with a pause at every step")
    args = parser.parse_args()
    state_dir = args.state_dir.resolve()
    check = Checks()
    server = viewer = None
    try:
        prepare(state_dir)
        check.server = server = Server(state_dir, "bot-server-1")
        if args.watch:
            prepare_client(state_dir, chat=True)
            viewer = start_client(state_dir, server, "bot-journey-client")
        server.wait_ready()
        if viewer is not None:
            viewer.wait_ready()
            server.show_to(viewer)
        implant = first_boot(server, check)
        expected = server.body("Bot2")
        check("the first server stops cleanly", server.stop(), server.log)
        check.server = server = Server(state_dir, "bot-server-2")
        server.wait_ready()
        if viewer is not None:
            server.show_to(viewer)
        second_boot(server, check, expected, implant)
        check("the second server stops cleanly", server.stop(), server.log)
        problems = [p for boot in (1, 2) for p in log_problems((state_dir / f"bot-server-{boot}.log").read_text("utf-8"))]
        check("the server logs show no error", not problems, "\n".join(problems[:20]))
    except (JourneyError, OSError) as error:
        check("the journey runs to its end", False, error)
    finally:
        for game in (viewer, server):
            if game is not None:
                game.stop()
    print(f"{'FAILED: ' + str(check.failed) if check.failed else 'All checks passed'}; evidence in {state_dir}")
    return 1 if check.failed else 0


if __name__ == "__main__":
    sys.exit(main())
