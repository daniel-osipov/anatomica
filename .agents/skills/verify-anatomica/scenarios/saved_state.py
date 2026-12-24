"""What a body and an implant's item remember: through a relog, through removal, and with data nobody should have made."""
from _pack import body, install, test_implants
from playtest import scenario

CORE = "core/src/main/java/io/github/danielosipov/anatomica/core"
INTERNAL = "neoforge/src/main/java/io/github/danielosipov/anatomica/internal"
STATE = [f"{CORE}/data/BodyJsonCodec.java", f"{CORE}/implant/ImplantCarry.java", f"{INTERNAL}/content/ImplantStateCodecs.java",
         f"{INTERNAL}/storage"]
BROW = "head#left_brow"
ON, OFF = r"playtest:light\[[^]]*,on", r"playtest:light\[[^]]*,off"
WIRE_LIMIT = 262144  # BodyStreamCodecs.MAX_BODY_JSON_LENGTH


def lantern(state):
    return f"minecraft:glowstone_dust[anatomica:implant_state={state}]"


@scenario("effects-2", covers=STATE, needs=["bot"], source="docs/SPEC.md 8.3")
def a_switched_on_ability_stays_on(t):
    """An ability that is switched on is still on after leaving and joining again, and after taking the implant out and putting it back."""
    with test_implants(t):
        bot = t.bot()
        install(t, "Bot", "playtest:lantern", BROW)
        body(t, "Bot", OFF)
        t.rcon('anatomica ability activate "playtest:lantern" playtest:light Bot')
        body(t, "Bot", ON)

        t.step("Leave and join again", at="Bot")
        t.saddle("player.despawn", name="Bot")
        t.saddle("player.spawn", name="Bot", x=8.5, y=-60, z=8.5, gameMode="survival")
        body(t, "Bot", ON)
        t.expect("minecraft:glowing", "data get entity Bot active_effects")

        t.step("Take it out and put it back", at="Bot")
        t.rcon("clear Bot", f'execute as Bot run anatomica remove "anatomica:{BROW}"')
        t.expect(r'"playtest:light": 1b', "data get entity Bot Inventory[{Slot:0b}]")
        seen = t.rcon("anatomica inspect Bot")
        t.check("the lantern is out", "playtest:lantern" not in seen, seen)
        bot.do("select_slot", slot=0)
        bot.do("use_item")
        body(t, "Bot", ON)


@scenario("implants-and-procedures", covers=[*STATE, f"{CORE}/maturation", f"{CORE}/runtime"], needs=["bot"], source="docs/SPEC.md 15.1")
def a_forged_growth_stage_does_no_harm(t):
    """An implant item with an impossible growth stage can be attached, and the server keeps running."""
    with test_implants(t):
        bot = t.bot()
        for stage in (-2147483648, 2147483647):
            t.rcon("anatomica reset Bot", "clear Bot")
            bot.hold(lantern(f"{{maturation:{{growth:{{elapsed_ticks:0L,reached_stage:{stage}}}}}}}"))
            bot.do("use_item")
            body(t, "Bot", r"growth=\d+/1000000\(stage 0/2")
            t.ticks(40)
            body(t, "Bot", r"growth=\d+/1000000\(stage 0/2")


@scenario("legless-hitbox-and-sync-persistence", covers=[*STATE, f"{INTERNAL}/network"], needs=["client"], source="docs/SPEC.md 11.6")
def a_huge_body_does_not_disconnect(t):
    """A player who attaches an implant with far too much data on it stays connected and can go on playing."""
    entries = 2400
    toggles = ",".join(f'"playtest:{"a" * 100}{n:04}":1b' for n in range(entries))
    t.check("the body is over the limit", len(toggles) > WIRE_LIMIT, len(toggles))
    with test_implants(t):
        slim = t.client("Slim")
        functions = t.game.server_dir / "world/datapacks/playtest/data/playtest/function"
        functions.mkdir(parents=True)
        (functions / "huge.mcfunction").write_text(f"item replace entity Slim hotbar.0 with {lantern(f'{{toggles:{{{toggles}}}}}')}\n")
        t.rcon("reload")
        slim.input("key:1 sleep:0.3")
        t.wait_until("the huge item in the hand", lambda: (t.rcon("function playtest:huge"), "glowstone_dust" in t.rcon("data get entity Slim SelectedItem.id"))[1])
        slim.input("sleep:0.5 click:3")
        body(t, "Slim", "playtest:lantern")
        t.wait_until("the server says that it left the body out", lambda: "Body too large to sync" in t.game.server_log())
        slim.input("sleep:2 key:3 sleep:0.3")
        t.expect(": 2$", "data get entity Slim SelectedItemSlot")
        seen = t.rcon("list")
        t.check("Slim is still online", "Slim" in seen, seen)
