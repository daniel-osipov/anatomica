"""Implants on players and mobs, the ability menu, items and corpses, as a player sees them."""
from _pack import body, game_time, install, lose, test_implants
from playtest import scenario

CORE = "core/src/main/java/io/github/danielosipov/anatomica/core"
INTERNAL = "neoforge/src/main/java/io/github/danielosipov/anatomica/internal"
LOOKS = [f"{INTERNAL}/client", f"{CORE}/view"]
MENU = [f"{INTERNAL}/client/ability", f"{INTERNAL}/client/hud", f"{INTERNAL}/network", f"{CORE}/ability"]
MOBS = [f"{INTERNAL}/mob", f"{CORE}/loadout", "neoforge/src/main/resources/data/anatomica/tags/entity_type"]
CORPSE = [f"{INTERNAL}/corpse", f"{CORE}/death"]
ITEMS = [f"{INTERNAL}/content", f"{INTERNAL}/decay", "neoforge/src/main/resources/assets/anatomica"]


def face_to_face(t):
    t.rcon("tp Slim 8.5 -60 8.5 0 0", "tp Wide 8.5 -60 11.3")
    wide = t.client("Wide")
    wide.aim(8.5, -59, 8.5)
    return wide


@scenario("hud-radial-zoom", covers=MENU, proves=["key:radial_menu"], needs=["client"], source="docs/SPEC.md 8.3, 13.1")
def the_ability_menu(t):
    """Holding R shows the abilities. Letting go over one uses it, a key pressed over one becomes its hotkey, and Escape uses nothing."""
    with test_implants(t):
        slim = t.client("Slim")
        install(t, "Slim", "anatomica_example:drive_arm", "left_arm")
        t.rcon("clear Slim")  # the removed arm would be in the hand
        slim.input("sleep:0.5 down:r sleep:0.4")
        slim.shot("menu_hints", "a round menu with one entry above the middle, and hints how to use an ability and how to set its hotkey")
        slim.input("move:0,-140 sleep:0.4")
        slim.shot("menu_open", "the entry above the middle is highlighted; the text in the middle names Overdrive, the implant and Left Arm")
        slim.input("key:Escape sleep:0.3 up:r sleep:0.4")
        seen = t.rcon("data get entity Slim active_effects")
        t.check("Escape uses nothing", "strength" not in seen, seen)
        slim.input("down:r sleep:0.4 move:0,-140 sleep:0.3 key:e sleep:0.3")
        slim.shot("menu_conflict", "the menu with a red line: E is used for something (the inventory), add Ctrl, Alt or Shift")
        slim.input("key:h sleep:0.4 move:0,140 sleep:0.2 up:r sleep:0.3")
        body(t, "Slim", "Hotkeys: .*h=anatomica_example:overdrive")
        seen = t.rcon("data get entity Slim active_effects")
        t.check("assigning uses nothing", "strength" not in seen, seen)
        slim.input("key:h")
        t.expect("minecraft:strength", "data get entity Slim active_effects")
        t.rcon("effect clear Slim")
        slim.input("sleep:1.2 down:r sleep:0.4 move:0,-140 sleep:0.3 up:r")
        t.expect("minecraft:strength", "data get entity Slim active_effects")


@scenario("hud-radial-zoom", covers=MENU, needs=["client"], source="docs/SPEC.md 8.4, 13.1")
def the_hud_tells_about_implants(t):
    """The HUD shows a pool, an ability with its hotkey, and a message when an implant stops working."""
    with test_implants(t):
        slim = t.client("Slim")
        install(t, "Slim", "anatomica_example:drive_arm", "left_arm")
        t.rcon('execute as Slim run anatomica ability bind h "anatomica:left_arm" anatomica_example:overdrive',
               "anatomica resource playtest:charge set 10 Slim", 'anatomica disable "anatomica:left_arm" 400 Slim')
        slim.input("sleep:0.6")
        seen = t.rcon("anatomica inspect Slim")
        t.check("the implant is disabled", "disabled" in seen, seen)
        slim.shot("hud_inactive", "top left: '[H] Overdrive' marked as inactive in red, a half full bar for the charge, and a message that the arm stopped working (disabled)")


@scenario("hud-radial-zoom", covers=MENU, needs=["client"], source="docs/SPEC.md 8.6")
def a_zooming_eye(t):
    """Holding its hotkey zooms, the mouse wheel zooms closer without changing the hotbar slot, and letting go ends it."""
    with test_implants(t):
        slim = t.client("Slim")
        t.rcon("setblock 0 -59 30 gold_block", "tp Slim 0.5 -60 0.5 0 0")
        install(t, "Slim", "playtest:zoom_eye", "left_eye")
        t.rcon('execute as Slim run anatomica ability bind v "anatomica:left_eye" playtest:zoom', "clear Slim")
        slim.input("key:1 sleep:0.5")
        slim.shot("zoom_none", "a small gold block far away in the middle of a normal view")
        slim.input("down:v sleep:0.6")
        slim.shot("zoom_half", "the gold block about twice as large, dark edges, no hand")
        slim.input("click:4 sleep:0.6")
        slim.shot("zoom_quarter", "the gold block about four times as large as without zoom, dark edges, no hand")
        t.expect(": 0$", "data get entity Slim SelectedItemSlot")
        slim.input("up:v sleep:0.6")
        slim.shot("zoom_over", "the small gold block again, no dark edges, the hand is back")


@scenario("visible-implants", covers=LOOKS, needs=["client"], source="docs/SPEC.md 11.2, 11.3, 11.6")
def others_see_implants_unless_hidden(t):
    """Others see a metal arm with its golden box. A hologram that is switched on makes it look like a natural arm."""
    with test_implants(t):
        wide = face_to_face(t)
        install(t, "Slim", "playtest:metal_arm", "left_arm")
        install(t, "Slim", "playtest:hologram", "head#left_brow")
        t.rcon("clear Slim")
        t.sleep(1.5)
        wide.shot("metal_arm", "another player from the front: the arm on the right of the picture is plain grey with a golden box around the forearm")
        t.expect("SUCCESS", 'execute as Slim run anatomica ability activate "playtest:hologram" playtest:switch')
        t.sleep(1.5)
        wide.shot("metal_arm_hidden", "the same player with two natural arms, no grey and no golden box")


@scenario("mob-bodies", covers=[*MOBS, *LOOKS], proves=["tags:entity_type/humanoid_mobs"], needs=["client"], source="docs/SPEC.md 4.1, 11.8, 16.1")
def mobs_wear_and_drop_implants(t):
    """A zombie spawns with a metal arm and without the other arm, and drops the implant. A cow cannot get a body."""
    with test_implants(t):
        wide = t.client("Wide")
        t.rcon("time set 18000", "summon zombie 8.5 -60 8.5", "data merge entity @e[type=zombie,limit=1] {IsBaby:0b,NoAI:1b,Rotation:[0f,0f]}",
               "effect give Wide night_vision 100 0 true", "tp Wide 8.5 -60 11.3")
        wide.aim(8.5, -59, 8.5)
        body(t, "@e[type=zombie,limit=1]", "right_arm=missing.*playtest:metal_arm|playtest:metal_arm.*right_arm=missing")
        wide.input("sleep:1.5")
        wide.shot("metal_zombie", "a zombie: the arm on the right of the picture is grey with a golden box, the other arm is gone")
        t.rcon("kill @e[type=zombie]")
        t.expect('implant": "playtest:metal_arm"', "data get entity @e[type=item,limit=1,nbt={Item:{id:\"anatomica:implant\"}}] Item")
        t.rcon("summon cow 8.5 -60 14.5")
        t.expect("No mob was changed", "anatomica mob assign @e[type=cow] playtest:metal_zombie")


@scenario("deficits-death-corpse", covers=[*CORPSE, *LOOKS], proves=["entity:corpse", "command:anatomica corpse clear"], needs=["client"], source="docs/SPEC.md 16")
def a_corpse_keeps_the_implants(t):
    """Where a player dies lies a corpse with their skin, their metal arm and without the lost leg. Explosions do not harm it. The player comes back whole."""
    with test_implants(t, corpses=True):
        wide = face_to_face(t)
        install(t, "Slim", "playtest:metal_arm", "left_arm")
        lose(t, "Slim", "right_leg")
        t.rcon("clear Slim", "kill Slim", "tp Wide 8.5 -59 10.5", "gamemode spectator Wide")
        t.expect("playtest:metal_arm", "data get entity @e[type=anatomica:corpse,limit=1]")
        body(t, "Slim", "Unmodified: true")
        t.rcon("summon tnt 8.5 -60 8.5 {fuse:0}")
        t.sleep(1.5)
        t.expect("count: 1", "execute if entity @e[type=anatomica:corpse]")
        t.rcon("fill 4 -61 4 13 -61 13 grass_block", "tp @e[type=anatomica:corpse] 8.5 -60 8.5", "kill @e[type=item]")
        wide.aim(8.5, -60, 8.5)
        wide.input("sleep:1")
        wide.shot("corpse", "a player with blonde hair lying on the ground: one arm is grey with a golden box, one leg is missing")
        t.expect("Removed 1 corpses", "anatomica corpse clear")
        t.expect("Test failed", "execute if entity @e[type=anatomica:corpse]")


@scenario("deficits-death-corpse", covers=[*CORPSE, f"{INTERNAL}/content"], needs=["client"], source="docs/SPEC.md 16.1")
def without_corpses_implants_drop(t):
    """Without corpses the implant of a dead player drops as an item. With keepInventory it stays in the body."""
    with test_implants(t):
        t.client("Slim")
        try:
            for keep in ("true", "false"):
                t.rcon(f"gamerule keepInventory {keep}", "tp Slim 8.5 -60 8.5")
                install(t, "Slim", "playtest:metal_arm", "left_arm")
                t.rcon("clear Slim", "kill Slim")
                body(t, "Slim", "left_arm=replaced" if keep == "true" else "left_arm=natural")
                t.expect("Test failed" if keep == "true" else "count: 1", 'execute if entity @e[type=item,nbt={Item:{id:"anatomica:implant"}}]')
                t.rcon("anatomica reset Slim")
                t.sleep(3.5)  # a player who just respawned cannot die
        finally:
            t.rcon("gamerule keepInventory false")


@scenario("implants-and-procedures", covers=ITEMS, proves=["item:implant", "itemGroup:anatomica"], needs=["client"], source="docs/SPEC.md 12, 14.2")
def items_and_creative_tab(t):
    """The creative tab holds every implant and body part. A removed implant comes back as its item, and an item names its implant."""
    with test_implants(t):
        slim = t.client("Slim")
        install(t, "Slim", "playtest:metal_arm", "left_arm")
        t.rcon("clear Slim", 'execute as Slim run anatomica remove "anatomica:left_arm"')
        t.expect('implant": "playtest:metal_arm"', "data get entity Slim Inventory")
        t.rcon("clear Slim", "gamemode creative Slim")
        slim.input("sleep:0.5 key:e sleep:0.6 move:172,-218 click:1 sleep:0.3 move:-332,50 click:1 sleep:0.4")
        slim.shot("creative_tab", "creative inventory with the title 'Anatomica': implants and body parts, among them arms and legs in 3D and a spider eye; plain squares are the placeholders; nothing in a pink and black checkerboard")
        slim.input("key:Escape")


@scenario("durational-procedures-and-decay", covers=ITEMS, needs=["client"], source="docs/SPEC.md 12.1")
def body_parts_rot(t):
    """A cut-off arm shows how long it stays fresh, and turns into rotten flesh when the time is over."""
    slim = t.client("Slim")
    t.rcon("clear Slim", "anatomica set anatomica:left_arm natural Slim")
    now = game_time(t)
    part = 'anatomica:body_part[anatomica:body_part="anatomica:left_arm",anatomica:freshness={{remaining_ticks:{0}L,decay_rate:1.0d,last_updated:{1}L}}]'
    t.rcon(f"item replace entity Slim hotbar.0 with {part.format(12000, now)}")
    slim.input("key:9 sleep:0.3 key:e sleep:0.5 move:-144,134 sleep:0.4")
    slim.shot("fresh_arm", "tooltip over the first hotbar slot in the inventory: 'Left Arm' and 'Fresh: about 599 s'; a green freshness bar below the item")
    slim.input("key:Escape")
    t.rcon(f"item replace entity Slim hotbar.0 with {part.format(40, game_time(t))}")
    t.expect("rotten_flesh", "data get entity Slim Inventory[{Slot:0b}]")
