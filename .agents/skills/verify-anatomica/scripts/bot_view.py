#!/usr/bin/env python3
"""Lets a real client on an invisible display look at simulated players and saves what it sees.

Checks the setup and the client log by itself; the PNG files in --state-dir need a look (features/player-life-with-bots.md).
Needs Linux with mutter, dbus-run-session and Xwayland. Exit code 0 means every check passed.
"""
import argparse
import gzip
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import sys
import uuid

sys.path.insert(0, str(Path(__file__).resolve().parent))

from bot_journey import (  # noqa: E402
    Checks, Client, JourneyError, Player, Server, log_problems, prepare, prepare_client, start_client, wait_for)
from smoke_harness import terminate_process_group  # noqa: E402

TRANSCRIPT = "bot-view.log"
STAGE_Y = -60
# The default skin follows from the name: Slim has slim arms, Wide has wide ones.
SLIM, WIDE = "Slim", "Wide"
DISPLAY_SCRIPT = """\
mutter --headless --wayland --no-x11 --virtual-monitor 1280x720 --wayland-display "$1" &
while [ ! -S "$XDG_RUNTIME_DIR/$1" ]; do kill -0 $! || exit 1; sleep 0.1; done
WAYLAND_DISPLAY="$1" exec Xwayland "$2" -geometry 1280x720 -ac
"""


def offline_uuid(name: str) -> uuid.UUID:
    return uuid.UUID(bytes=hashlib.md5(f"OfflinePlayer:{name}".encode()).digest(), version=3)


def nbt_string(text: str) -> bytes:
    return struct.pack(">H", len(text)) + text.encode("ascii")


def with_foreign_arm(player_data: bytes, donor: str) -> bytes:
    """Adds a left arm that came from the donor to saved player data. No command can transplant a part."""
    def tag(kind: int, name: str, payload: bytes) -> bytes:
        return bytes([kind]) + nbt_string(name) + payload

    end = b"\x00"
    origin = (tag(8, "kind", nbt_string("player")) + tag(8, "uuid", nbt_string(str(offline_uuid(donor))))
              + tag(8, "name", nbt_string(donor)) + end)
    arm = tag(10, "anatomica:left_arm", tag(8, "state", nbt_string("natural")) + tag(10, "origin", origin) + end)
    head, body, rest = player_data.partition(tag(10, "anatomica:body", b""))
    before, parts, after = rest.partition(tag(10, "parts", b""))
    if not body or not parts or b"anatomica:left_arm" in rest:
        raise JourneyError("the saved player has no body with a natural left arm of their own")
    return head + body + before + parts + arm + after


class Display:
    def __init__(self, state_dir: Path):
        for program in ("mutter", "dbus-run-session", "Xwayland"):
            if shutil.which(program) is None:
                raise JourneyError(f"blocked: {program} is not installed")
        number = next(n for n in range(77, 200) if not Path(f"/tmp/.X11-unix/X{n}").exists())
        self.name = f":{number}"
        self.socket = Path(f"/tmp/.X11-unix/X{number}")
        with open(state_dir / "bot-view-display.log", "w", encoding="utf-8") as out:
            self.process = subprocess.Popen(
                ["dbus-run-session", "--", "sh", "-c", DISPLAY_SCRIPT, "sh", f"wl-anatomica-{os.getpid()}", self.name],
                stdin=subprocess.DEVNULL, stdout=out, stderr=subprocess.STDOUT, start_new_session=True)

    def wait_ready(self) -> None:
        wait_for("the invisible display", self.socket.exists, self.process, 30)

    def stop(self) -> None:
        terminate_process_group(self.process.pid)


def transplant(server: Server, bot: Player, donor: str) -> None:
    # Any change makes the server save a body.
    bot.run("anatomica set anatomica:left_ear missing")
    server.call("player.despawn", name=bot.name)
    data = server.game_dir / "world" / "playerdata" / f"{offline_uuid(bot.name)}.dat"
    data.write_bytes(gzip.compress(with_foreign_arm(gzip.decompress(data.read_bytes()), donor)))
    bot.join()


def death_time(server: Server, name: str) -> int:
    reply = server.command(f"data get entity {name} DeathTime")
    found = re.search(r"(\d+)s$", reply.strip())
    return int(found.group(1)) if found else -1


def housings(server: Server, client: Client, check: Checks, slim: Player, wide: Player) -> None:
    """Shows the centered housing of the arm blade on every kind of arm. A disabled blade leaves only the housing."""
    pack = server.game_dir / "world" / "datapacks" / "bot-view"
    loadout = pack / "data" / "bot_view" / "anatomica" / "mob_loadout" / "bladed_skeleton.json"
    loadout.parent.mkdir(parents=True, exist_ok=True)
    (pack / "pack.mcmeta").write_text(json.dumps({"pack": {"pack_format": 48, "description": "bot_view.py"}}))
    loadout.write_text(json.dumps({"schema_version": 1, "entities": ["minecraft:skeleton"], "chance": 0, "sets": [
        {"weight": 1, "implants": [{"id": "anatomica_example:cyber_arm", "part": "anatomica:left_arm"},
                                   {"id": "anatomica_example:arm_blade"}]}]}))
    server.command("reload")
    server.command(f"summon minecraft:skeleton 0.5 {STAGE_Y} 0.5 {{NoAI:1b,Silent:1b,Rotation:[0f,0f],"
                   "ArmorItems:[{},{},{},{id:\"minecraft:glass\"}]}")
    reply = server.command("anatomica mob assign @e[type=minecraft:skeleton] bot_view:bladed_skeleton")
    check("the skeleton gets its implants", "1" in reply, reply)
    for bot in (slim, wide):
        bot.run("anatomica reset")
        bot.run('anatomica install anatomica_example:cyber_arm "anatomica:left_arm"')
        bot.run("anatomica install anatomica_example:arm_blade")
        bot.run('anatomica disable "anatomica_example:arm_blade" 2000')
    client.shot("housings")
    server.scene("Housings around a slim, a skeleton's and a wide arm")
    server.command("kill @e[type=minecraft:skeleton]")

    server.command("gamemode survival Viewer")
    server.command('execute as Viewer run anatomica install anatomica_example:cyber_arm "anatomica:right_arm"')
    server.command("execute as Viewer run anatomica install anatomica_example:arm_blade")
    server.command('execute as Viewer run anatomica disable "anatomica_example:arm_blade" 2000')
    # The removed natural arm would be held in front of the new one.
    server.command("clear Viewer")
    client.shot("housing_first_person")
    server.scene("The housing in first person")
    server.command("execute as Viewer run anatomica reset")
    server.command("gamemode spectator Viewer")
    for bot in (slim, wide):
        bot.run("anatomica reset")


def look(server: Server, client: Client, check: Checks) -> None:
    for command in ("gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set 6000",
                    "kill @e[type=!minecraft:player]", "gamemode spectator Viewer"):
        server.command(command)
    slim, wide = Player(server, SLIM), Player(server, WIDE)
    places = {slim: {"x": -0.5, "y": STAGE_Y, "z": 0.5}, wide: {"x": 1.5, "y": STAGE_Y, "z": 0.5}}
    for bot, place in places.items():
        bot.join(**place)
        server.command(f"op {bot.name}")
    server.command(f"tp Viewer 0.5 {STAGE_Y} 3.8 180 12")
    client.shot("natural")
    server.scene("Slim and Wide")

    transplant(server, slim, WIDE)
    transplant(server, wide, SLIM)
    arms = [server.body(name).parts["anatomica:left_arm"] for name in (SLIM, WIDE)]
    check("both players have a foreign left arm", all(arm != "natural" and "missing" not in arm for arm in arms), arms)
    client.shot("foreign_arms")
    server.scene("Swapped left arms")

    for bot in (slim, wide):
        bot.run("anatomica set anatomica:skin missing")
    client.shot("skinless_foreign_arms")
    server.scene("Without skin")

    slim.run("anatomica reset")
    for bot in (slim, wide):
        server.command(f"gamemode spectator {bot.name}")
    client.shot("spectators")
    server.scene("Spectators; Wide has no skin")
    for bot, place in places.items():
        server.command(f"gamemode survival {bot.name}")
        server.command(f"tp {bot.name} {place['x']} {place['y']} {place['z']} 0 0")

    wide.run("anatomica reset")
    wide.run('anatomica install anatomica_example:cyber_arm "anatomica:left_arm"')
    wide.run("anatomica install anatomica_example:holo_sleeve")
    client.shot("sleeve_off")
    server.scene("A cyber arm")
    for name in ("sleeve_on", "sleeve_off_again"):
        reply = wide.run('anatomica ability activate "anatomica_example:holo_sleeve" anatomica_example:hologram')
        check(f"the hologram switches for {name}", reply.endswith("SUCCESS"), reply)
        client.shot(name)
        server.scene(name.replace("_", " ").capitalize())

    housings(server, client, check, slim, wide)

    # Slow ticks stretch the one second in which a dying player is visible. Without a corpse nothing hides them.
    for leg in ("left_leg", "right_leg"):
        slim.run(f"anatomica set anatomica:{leg} missing")
    server.command("gamerule keepInventory true")
    client.shot("legless")
    server.command("tick rate 4")
    server.command(f"kill {slim.name}")
    wait_for("the fall of the dying player", lambda: death_time(server, slim.name) >= 12, server.process, 30)
    client.shot("legless_dying", settle_ticks=1)
    after = death_time(server, slim.name)
    check("the picture shows the dying player", 12 <= after < 20, after)
    server.command("tick rate 20")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--state-dir", type=Path, required=True, help="evidence directory outside the repository")
    parser.add_argument("--watch", action="store_true", help="show the client in a window, with a pause at every step")
    args = parser.parse_args()
    state_dir = args.state_dir.resolve()
    check = Checks()
    running = []
    try:
        prepare(state_dir)
        prepare_client(state_dir, chat=False)
        (state_dir / TRANSCRIPT).unlink(missing_ok=True)
        display = None if args.watch else Display(state_dir)
        if display is not None:
            running.append(display)
        server = Server(state_dir, "bot-view-server", TRANSCRIPT)
        running.append(server)
        if display is not None:
            display.wait_ready()
        client = start_client(state_dir, server, "bot-view-client", display.name if display is not None else None)
        running.append(client)
        server.wait_ready()
        client.wait_ready()
        if args.watch:
            server.show_to(client)
        else:
            client.join()
        look(server, client, check)
        check("the client quits cleanly", client.stop(), client.log)
        check("the server stops cleanly", server.stop(), server.log)
        problems = log_problems(server.log.read_text("utf-8", "replace"))
        problems += [line for line in client.log.read_text("utf-8", "replace").splitlines()
                     if re.search(r"danielosipov|/(ERROR|FATAL)\].*io\.gi\.da\.an", line) and "INFO]" not in line
                     and "DEBUG]" not in line and "WARN]" not in line]
        check("the logs show no error of the mod", not problems, "\n".join(problems[:20]))
    except (JourneyError, OSError) as error:
        check("the journey runs to its end", False, error)
    finally:
        for process in reversed(running):
            process.stop()
    print(f"{'FAILED: ' + str(check.failed) if check.failed else 'All checks passed'}; pictures in {state_dir}")
    return 1 if check.failed else 0


if __name__ == "__main__":
    sys.exit(main())
