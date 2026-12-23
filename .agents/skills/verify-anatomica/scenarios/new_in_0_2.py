"""Keys, sight and right clicks: what only a real client can show of the features from 0.2.0."""
from _pack import install, test_implants
from playtest import scenario

CORE = "core/src/main/java/io/github/danielosipov/anatomica/core"
INTERNAL = "neoforge/src/main/java/io/github/danielosipov/anatomica/internal"
KEYS = [f"{INTERNAL}/client/ability", f"{INTERNAL}/runtime/AbilityServerHandler.java", f"{INTERNAL}/runtime/RuntimeServiceImpl.java",
        f"{INTERNAL}/network", f"{CORE}/ability"]
SIGHT = [f"{INTERNAL}/client/DeficitClient.java", f"{INTERNAL}/deficit", f"{CORE}/view/SightCover.java"]
ATTACH = [f"{INTERNAL}/content", "neoforge/src/main/resources/assets/anatomica/lang", "neoforge/src/main/resources/data/anatomica/tags/item"]
ENDERMAN = "@e[type=enderman,limit=1]"
IS_ANGRY = f"attribute {ENDERMAN} minecraft:generic.movement_speed modifier value get minecraft:attacking"


def effects(t):
    return t.rcon("data get entity Slim active_effects")


@scenario("hud-radial-zoom", covers=KEYS, needs=["client"], source="docs/SPEC.md 8.3")
def a_mods_key_holds_an_ability(t):
    """A mod's own key activates an ability when it goes down, and releases it only when it goes up or a screen opens."""
    with test_implants(t):
        slim = t.client("Slim")
        for how, end in (("letting go of the key", "up:g"), ("opening the inventory", "key:e")):
            t.step(f"Release by {how}", at="Slim")
            t.rcon("anatomica reset Slim", "effect clear Slim")
            install(t, "Slim", "anatomica_example:drive_arm", "left_arm")
            slim.input("sleep:0.5 down:g")
            t.expect("minecraft:strength", "data get entity Slim active_effects")
            slim.input("sleep:1.5")
            seen = effects(t)
            t.check("not released while the key is down", "minecraft:glowing" not in seen, seen)
            slim.input(end)
            t.expect("minecraft:glowing", "data get entity Slim active_effects")
            if end != "up:g":
                slim.input("up:g key:Escape")


@scenario("deficits-death-corpse", covers=SIGHT, needs=["client"], source="docs/SPEC.md 9.10")
def covers_darken_the_sight(t):
    """One cover darkens its half of the screen, two darken everything. The HUD stays."""
    with test_implants(t):
        slim = t.client("Slim")
        install(t, "Slim", "playtest:blinder", "head#left_brow")
        slim.input("sleep:0.7")
        slim.shot("cover_left", "the left half of the view is black up to a hard edge in the middle, the right half is normal; hearts and hotbar are visible")
        install(t, "Slim", "playtest:blinder", "head#right_brow")
        slim.input("sleep:0.7")
        slim.shot("cover_both", "the whole view is black; hearts and hotbar are visible")


@scenario("deficits-death-corpse", covers=SIGHT, needs=["client"], source="docs/SPEC.md 9.10")
def endermen_ignore_the_blind(t):
    """With both eyes covered a player can stare at an Enderman. With one eye open it attacks."""
    with test_implants(t):
        slim = t.client("Slim")
        try:
            t.rcon("time set 18000", "tp Slim 8.5 -60 8.5")
            install(t, "Slim", "playtest:blinder", "head#left_brow")
            install(t, "Slim", "playtest:blinder", "head#right_brow")
            t.rcon('summon enderman 8.5 -60 14.5 {attributes:[{id:"minecraft:generic.movement_speed",base:0.0}]}')
            slim.aim(8.5, -57.45, 14.5)
            slim.input("sleep:3")
            seen = t.rcon(IS_ANGRY)
            t.check("the Enderman stays calm", "has no modifier" in seen, seen)
            t.rcon('execute as Slim run anatomica remove "anatomica:head#right_brow"')
            slim.aim(8.5, -57.45, 14.5)
            t.expect("Value of modifier", IS_ANGRY)
        finally:
            t.rcon("kill @e[type=enderman]", "time set 6000")


@scenario("implants-and-procedures", covers=ATTACH, proves=["tags:item/attach_on_use", "item:body_part"], needs=["client"], source="docs/SPEC.md 14.2.2")
def a_right_click_attaches(t):
    """A right click puts a spider eye into an empty socket and an arm back on, and uses up one item. Without a free place it says so."""
    with test_implants(t):
        slim = t.client("Slim")
        t.rcon("anatomica set anatomica:right_eye missing Slim", "anatomica set anatomica:left_arm missing Slim", "clear Slim",
               "item replace entity Slim hotbar.0 with minecraft:spider_eye 2",
               'item replace entity Slim hotbar.1 with anatomica:body_part[anatomica:body_part="anatomica:left_arm"]')
        slim.input("key:1 sleep:0.5 click:3")
        t.expect(r"right_eye=replaced\(repl=playtest:spider_eye", "anatomica inspect Slim")
        t.expect("count: 1", "data get entity Slim Inventory[{Slot:0b}]")
        slim.input("sleep:0.5 click:3")
        slim.shot("no_free_place", "text above the hotbar: 'There is no free place for Spider Eye'; one spider eye is left in the first slot")
        slim.input("key:2 sleep:0.5 click:3")
        t.expect("left_arm=natural", "anatomica inspect Slim")
        t.check("the arm item is used up", "body_part" not in t.rcon("data get entity Slim Inventory"), "still there")
