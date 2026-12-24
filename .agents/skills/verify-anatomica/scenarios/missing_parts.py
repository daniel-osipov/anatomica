"""What a player notices when a body part is missing (docs/SPEC.md 9 and 10)."""
import json
import re

from _pack import body, game_time, lose, number
from playtest import manual, scenario

CORE = "core/src/main/java/io/github/danielosipov/anatomica/core"
INTERNAL = "neoforge/src/main/java/io/github/danielosipov/anatomica/internal"
RULES = [f"{INTERNAL}/deficit", f"{INTERNAL}/client/DeficitClient.java", f"{CORE}/deficit",
         "core/src/main/resources/data/anatomica/anatomica/deficit", "core/src/main/resources/data/anatomica/model"]
FEATURE = "deficits-death-corpse"


def distance(t, slim, keys, seconds=2):
    """How far Slim gets with these keys on open ground. Both ends are at rest, so the way does not depend on the speed of this script."""
    t.rcon("tp Slim 0.5 -60 -20.5 0 0")
    slim.input("sleep:0.4")
    slim.input(*(f"down:{key}" for key in keys), f"sleep:{seconds}", *(f"up:{key}" for key in reversed(keys)), "sleep:0.6")
    return number(t, "Slim", "Pos[2]") + 20.5


@scenario(FEATURE, covers=RULES, needs=["client"], source="docs/SPEC.md 9.7, 9.10")
def missing_eyes_darken_the_view(t):
    """Without the left eye the left half of the view is black, without both everything is. In Creative the view is clear."""
    slim = t.client("Slim")
    lose(t, "Slim", "left_eye")
    slim.input("sleep:0.7")
    slim.shot("eye_left", "the left half of the view is black, the right half is normal; hearts and hotbar are visible")
    lose(t, "Slim", "right_eye")
    slim.input("sleep:0.7")
    slim.shot("eye_both", "the whole view is black; hearts and hotbar are visible")
    t.rcon("gamemode creative Slim")
    slim.input("sleep:0.7")
    slim.shot("eye_creative", "a normal bright view without any black area; no hearts, because the player is in Creative")


@scenario(FEATURE, covers=RULES, proves=["damage_type:vital_failure"], needs=["client"], source="docs/SPEC.md 9.7, 16.1")
def a_missing_heart_kills_after_ten_seconds(t):
    """Without a heart a countdown runs. After ten seconds the player dies, and respawns with a heart. In Creative the countdown stands still."""
    slim = t.client("Slim")
    t.rcon("gamemode creative Slim")
    lose(t, "Slim", "heart")
    t.sleep(1.5)
    seen = t.rcon("anatomica inspect Slim")
    t.check("the countdown stands still in Creative", "no_circulation=200t" in seen, seen)
    deaths = t.game.server_log().count("Slim's body gave out")
    start = game_time(t)
    t.rcon("gamemode survival Slim")
    t.wait_until("the player dies", lambda: t.game.server_log().count("Slim's body gave out") > deaths)
    took = game_time(t) - start
    t.check("after 200 ticks", 195 <= took <= 215, took)
    body(t, "Slim", "heart=natural")


@scenario(FEATURE, covers=RULES, needs=["client"], source="docs/SPEC.md 9.7")
def a_missing_heart_warns(t):
    """While the countdown runs, the player reads the seconds and the whole screen pulses red."""
    slim = t.client("Slim")
    lose(t, "Slim", "heart")
    # It pulses once per second, so one of two pictures shows it.
    slim.input("sleep:2")
    for shot in ("heart_warning_1", "heart_warning_2"):
        slim.shot(shot, "text above the hotbar: 'Vital failure in N s' with N below 10; the whole view is tinted red on at least one of the two pictures, and you can still see through it")
        slim.input("sleep:0.4")


@scenario(FEATURE, covers=RULES, needs=["client"], source="docs/SPEC.md 9.14")
def without_lungs_a_player_drowns_on_land(t):
    """Without lungs the air bubbles run out on dry land, then it hurts by one heart at a time. Water Breathing gives the air back."""
    slim = t.client("Slim")
    lose(t, "Slim", "lungs")
    t.wait_until("the air runs low", lambda: number(t, "Slim", "Air") < 200)
    slim.shot("lungs_air", "a row of air bubbles above the food bar, although the player stands on grass under the open sky")
    t.rcon("effect give Slim water_breathing 100")
    t.wait_until("Water Breathing gives air back", lambda: number(t, "Slim", "Air") >= 299)
    t.rcon("effect clear Slim")
    t.expect(r": 18\.0f", "data get entity Slim Health", seconds=25)


@scenario(FEATURE, covers=RULES, needs=["client"], source="docs/SPEC.md 9.2, 9.6; core/src/main/resources/data/anatomica/model/hopping.json")
def missing_legs_slow_a_player_down(t):
    """With one leg a player walks a third slower and cannot sprint. Without legs they crawl, and hopping is faster than crawling."""
    slim = t.client("Slim")
    walk, sprint = distance(t, slim, ["w"]), distance(t, slim, ["Control_L", "w"])
    t.check("a healthy player sprints", sprint > walk * 1.15, (walk, sprint))
    lose(t, "Slim", "left_leg")
    limp, limp_sprint = distance(t, slim, ["w"]), distance(t, slim, ["Control_L", "w"])
    t.check("65 % of the speed with one leg", 0.55 < limp / walk < 0.75, (walk, limp))
    t.check("no sprint with one leg", limp_sprint < limp * 1.1, (limp, limp_sprint))
    lose(t, "Slim", "right_leg")
    crawl, hop = distance(t, slim, ["w"]), distance(t, slim, ["w", "space"])
    t.check("35 % of the speed without legs", 0.27 < crawl / walk < 0.43, (walk, crawl))
    t.check("hopping is faster than crawling", hop > crawl * 1.2, (crawl, hop))


@scenario("legless-hitbox-and-sync-persistence", covers=[*RULES, f"{INTERNAL}/client", "neoforge/src/main/java"], needs=["client"], source="docs/SPEC.md 10")
def legless_players_are_low(t):
    """A player without legs is lower for others too, and gets through a gap of one block while sneaking. With legs they do not."""
    slim, wide = t.client("Slim"), t.client("Wide")
    t.rcon("fill 7 -60 12 9 -58 12 stone", "setblock 8 -60 12 air")

    def sneaks_through():
        t.rcon("tp Slim 8.5 -60 11.3 0 0")
        slim.input("sleep:0.4 down:Shift_L sleep:0.3 down:w sleep:6 up:w up:Shift_L sleep:0.3")
        return number(t, "Slim", "Pos[2]") > 12.5
    t.check("a healthy player does not fit", not sneaks_through())
    lose(t, "Slim", "left_leg", "right_leg")
    t.check("a legless player fits", sneaks_through(), t.rcon("data get entity Slim Pos"))
    t.rcon("fill 7 -60 12 9 -58 12 air", "tp Slim 8.5 -60 8.5 0 0", "tp Wide 8.5 -60 11.3")
    wide.aim(8.5, -59, 8.5)
    wide.input("sleep:1")
    wide.shot("legless_player", "another player from the front: head, arms and torso directly on the grass, no legs")


@scenario(FEATURE, covers=[*RULES, "neoforge/src/main/resources/data/anatomica/tags/item/two_handed.json"], proves=["tags:item/two_handed"], needs=["client"],
          source="docs/SPEC.md 9.3, 9.9")
def one_hand_cannot_do_everything(t):
    """With one hand a bow cannot be drawn and the offhand stays empty; what was in it moves to the inventory."""
    slim = t.client("Slim")

    def shoots():
        t.rcon("kill @e[type=arrow]", "item replace entity Slim hotbar.0 with bow", "item replace entity Slim hotbar.1 with arrow 8")
        slim.input("key:1 sleep:0.4 mdown:3 sleep:1.3 mup:3 sleep:0.4")
        return "count" in t.rcon("execute if entity @e[type=arrow]")
    t.check("two hands draw a bow", shoots())
    t.rcon("item replace entity Slim weapon.offhand with shield")
    lose(t, "Slim", "left_arm")
    t.expect("Found no elements", "data get entity Slim Inventory[{Slot:-106b}]")
    t.expect("minecraft:shield", "data get entity Slim Inventory")
    slim.input("key:1 sleep:0.2 key:f sleep:0.4")
    t.expect("Found no elements", "data get entity Slim Inventory[{Slot:-106b}]")
    t.check("one hand cannot draw a bow", not shoots())


@scenario(FEATURE, covers=RULES, needs=["client"], source="docs/SPEC.md 9.3")
def the_other_hand_takes_over(t):
    """Without the right arm a player holds the item in the left hand, in their own view and for others."""
    slim, wide = t.client("Slim"), t.client("Wide")
    t.rcon("tp Slim 8.5 -60 8.5 0 0", "tp Wide 8.5 -60 11.3", "item replace entity Slim hotbar.0 with diamond_sword")
    wide.aim(8.5, -59, 8.5)
    lose(t, "Slim", "right_arm")
    slim.input("key:1 sleep:1")
    slim.shot("left_hand_own", "first person: a diamond sword on the left side of the view, nothing on the right side")
    wide.shot("left_hand_other", "another player from the front: no arm on the left of the picture; the arm on the right holds a diamond sword")


@scenario(FEATURE, covers=RULES, needs=["client"], source="docs/SPEC.md 9.4")
def without_arms(t):
    """Without arms a player picks things up only into the first slot, hits for half a heart, cannot eat, but still opens a gate."""
    slim = t.client("Slim")
    lose(t, "Slim", "left_arm", "right_arm")
    t.rcon("clear Slim", "tp Slim 8.5 -60 8.5 0 0", "summon item 8.5 -60 8.5 {Item:{id:golden_apple,count:1}}")
    t.expect("golden_apple", "data get entity Slim Inventory[{Slot:0b}]")
    t.rcon("summon item 8.5 -60 8.5 {Item:{id:stone,count:1}}")
    t.sleep(1.5)
    seen = t.rcon("data get entity Slim Inventory")
    t.check("a second thing stays on the ground", "stone" not in seen, seen)
    slim.input("key:1 sleep:0.3 mdown:3 sleep:2 mup:3")
    t.expect("golden_apple", "data get entity Slim Inventory[{Slot:0b}]")
    t.rcon("item replace entity Slim hotbar.0 with netherite_sword", "summon cow 8.5 -60 10.5 {NoAI:1b,Silent:1b}")
    slim.aim(8.5, -59.2, 10.5)
    slim.input("sleep:1 click:1")
    t.expect(r": 9\.0f", "data get entity @e[type=cow,limit=1] Health")
    t.rcon("kill @e[type=cow]", "setblock 8 -60 10 oak_fence_gate")
    slim.aim(8.5, -59.5, 10.5)
    slim.input("sleep:1.2 click:3")
    t.expect("Test passed", "execute if block 8 -60 10 oak_fence_gate[open=true]")


@scenario(FEATURE, covers=RULES, needs=["client"], source="docs/SPEC.md 9.5")
def without_digestion_food_does_not_feed(t):
    """Without digestion steak fills nothing, but a golden apple still gives its effects. A healthy player gets eight points from a steak."""
    slim = t.client("Slim")

    def eat(food):
        t.rcon("effect give Slim hunger 60 255 true")
        t.wait_until("hungry", lambda: number(t, "Slim", "foodLevel") <= 8)
        t.rcon("effect clear Slim", f"item replace entity Slim hotbar.0 with {food} 2")
        before = number(t, "Slim", "foodLevel")
        slim.input("key:1 sleep:0.3 mdown:3 sleep:1.9 mup:3 sleep:0.3")
        t.expect("count: 1", "data get entity Slim Inventory[{Slot:0b}]")
        return number(t, "Slim", "foodLevel") - before
    gained = eat("cooked_beef")
    t.check("steak feeds a healthy player", gained == 8, gained)
    lose(t, "Slim", "digestion")
    gained = eat("cooked_beef")
    t.check("steak feeds nothing", gained <= 0, gained)
    gained = eat("golden_apple")
    t.check("a golden apple feeds nothing", gained <= 0, gained)
    t.expect("minecraft:absorption", "data get entity Slim active_effects")


@scenario("skin-and-concealment", covers=[*RULES, f"{INTERNAL}/client/render", "neoforge/src/main/resources/assets/anatomica/textures"], needs=["client"],
          source="docs/SPEC.md 9.13, 11.7")
def without_skin(t):
    """Without skin a player shows their muscles to others and takes double damage, but not from magic."""
    slim, wide = t.client("Slim"), t.client("Wide")
    t.rcon("tp Slim 8.5 -60 8.5 0 0", "tp Wide 8.5 -60 11.3")
    wide.aim(8.5, -59, 8.5)
    lose(t, "Slim", "skin")
    wide.input("sleep:1")
    wide.shot("skinless", "another player from the front whose whole body is red muscle instead of the blonde Alex-like skin")
    t.rcon("damage Slim 2 minecraft:mob_attack")
    t.expect(r": 16\.0f", "data get entity Slim Health")
    t.sleep(1)
    t.rcon("damage Slim 2 minecraft:magic")
    t.expect(r": 14\.0f", "data get entity Slim Health")


@scenario(FEATURE, covers=RULES, needs=["client"], source="docs/SPEC.md 9.11")
def deaf_players_see_no_subtitles(t):
    """With subtitles on, a player without ears gets none. With ears they read what they hear."""
    wide = t.client("Wide")
    for shot, expect in (("ears_subtitle", "a subtitle box at the bottom right that says 'Bell rings'"),
                         ("ears_deaf", "no subtitle box at the bottom right")):
        t.step(expect)
        t.rcon("execute at Wide run playsound block.bell.use master Wide ~ ~ ~ 1")
        t.sleep(0.5)
        wide.shot(shot, f"a normal view with {expect}")
        lose(t, "Wide", "left_ear", "right_ear")
        t.sleep(4)


@scenario(FEATURE, covers=[f"{INTERNAL}/command/DeathCommands.java", f"{INTERNAL}/corpse", f"{INTERNAL}/config"],
          proves=["damage_type:self_termination", "command:anatomica die"], needs=["bot"], source="docs/SPEC.md 9.8, 19.1")
def every_player_can_give_up(t):
    """A player without operator rights dies with /anatomica die, unless they hold a Totem. They cannot change their body with commands."""
    bot = t.bot()
    denied = bot.do("command", command="anatomica set left_arm missing")
    t.check("changing the body is refused", not denied["success"], denied)
    t.rcon("item replace entity Bot weapon.offhand with totem_of_undying")
    bot.do("command", command="anatomica die")
    t.check("the Totem saves", bot.state()["isAlive"], bot.state())
    t.expect("Found no elements", "data get entity Bot Inventory[{Slot:-106b}]")
    t.ticks(20)
    bot.do("command", command="anatomica die")
    t.wait_until("the death message", lambda: "Bot ended their own life" in t.game.server_log())
    bot.do("respawn")  # who leaves dead comes back dead, and nobody operates on the dead: later scenarios would fail
    t.wait_until("the bot is alive again", lambda: bot.state()["isAlive"])


@scenario(FEATURE, covers=RULES, needs=["bot"], source="docs/SPEC.md 9.2, 9.7")
def lost_hands_and_hearts_in_numbers(t):
    """With one hand a player mines at half the speed, without hands at a fifth. Leaving the game does not reset the countdown without a heart."""
    t.bot()
    speed = "attribute Bot minecraft:player.block_break_speed get"
    t.expect(r"is 1\.0$", speed)
    lose(t, "Bot", "left_arm")
    t.expect(r"is 0\.5$", speed)
    lose(t, "Bot", "right_arm")
    t.expect(r"is 0\.(2|19999\d*|20000\d*)$", speed)

    def left():
        return int(re.search(r"no_circulation=(\d+)t", body(t, "Bot", r"no_circulation=\d+t"))[1])
    t.rcon("anatomica reset Bot")
    lose(t, "Bot", "heart")
    t.ticks(80)
    before = left()
    t.check("the countdown runs", 60 <= before <= 125, before)
    t.saddle("player.despawn", name="Bot")
    t.ticks(60)
    t.saddle("player.spawn", name="Bot", x=8.5, y=-60, z=8.5, gameMode="survival")
    after = left()
    t.check("it goes on where it stopped", before - 40 <= after <= before, (before, after))
    t.rcon("anatomica reset Bot")


@manual(FEATURE, covers=[f"{INTERNAL}/client/DeficitClient.java", "core/src/main/resources/data/anatomica/model/hearing.json"],
        why="the harness mutes its games, and nothing here can judge sound")
def hearing_with_one_ear(t):
    """Use headphones. A note plays every two seconds, in turn on your left and on your right; the text above the hotbar names the real side. Your left ear is missing: you should hear every note on the right, never on the left. Open the chat and click to compare with both ears or without the right one; one ear should be a little quieter than two."""
    pack = t.game.server_dir / "world/datapacks/playtest_ears"
    functions = pack / "data/playtest/function"
    functions.mkdir(parents=True, exist_ok=True)
    (pack / "pack.mcmeta").write_text(json.dumps({"pack": {"pack_format": 48, "description": "Notes on both sides"}}))
    for side, other, place in (("left", "right", "^5 ^1 ^"), ("right", "left", "^-5 ^1 ^")):
        (functions / f"{side}.mcfunction").write_text("\n".join((
            f"execute as {t.player} at @s rotated ~ 0 run playsound minecraft:block.note_block.pling master @s {place} 1 1",
            f'title {t.player} actionbar {{"text": "The note is on your {side.upper()}"}}',
            f"schedule function playtest:{other} 40t replace")) + "\n")
    choices = {"both_ears": ("natural", "natural"), "no_left_ear": ("missing", "natural"), "no_right_ear": ("natural", "missing")}
    for name, (left, right) in choices.items():
        (functions / f"{name}.mcfunction").write_text(f"anatomica set anatomica:left_ear {left} {t.player}\nanatomica set anatomica:right_ear {right} {t.player}\n")
    lose(t, t.player, "left_ear")
    t.rcon("reload", "function playtest:left", f"tellraw {t.player} " + json.dumps([
        {"text": f"[{name.replace('_', ' ')}] ", "color": "aqua", "clickEvent": {"action": "run_command", "value": f"/function playtest:{name}"}} for name in choices]))


@manual("legless-hitbox-and-sync-persistence", covers=["core/src/main/resources/data/anatomica/model/hopping.json"], why="how it feels cannot be measured")
def hopping_feels_right(t):
    """You have no legs. Hold W and space and follow the lane: 16 blocks flat, a gap to hop over, slabs up and down, and a tunnel one block high. Hopping should feel slow but playable, faster than crawling, and without jerks. For the tunnel, let go of space and sneak: you bend forward and fit in."""
    t.rcon("fill -2 -61 3 2 -61 40 smooth_stone",  # the lane, with a line every four blocks
           *(f"fill -2 -61 {z} 2 -61 {z} yellow_concrete" for z in (4, 8, 12, 16, 20)),
           "fill -2 -61 23 2 -61 23 smooth_stone_slab",  # half a block deep, so that nobody is caught in it
           "fill -2 -60 27 2 -60 27 smooth_stone_slab", "fill -2 -60 28 2 -60 29 smooth_stone", "fill -2 -60 30 2 -60 30 smooth_stone_slab",
           "fill -2 -60 33 2 -59 37 stone_bricks", "fill 0 -60 33 0 -60 37 air",
           "fill -2 -61 40 2 -61 40 lime_concrete")
    lose(t, t.player, "left_leg", "right_leg")
