"""The client's settings, its inputs, and looks that no server test can see."""
import re

from _pack import body, install, lose, settings, test_implants
from playtest import scenario

CORE = "core/src/main/java/io/github/danielosipov/anatomica/core"
INTERNAL = "neoforge/src/main/java/io/github/danielosipov/anatomica/internal"
CLIENT = f"{INTERNAL}/client"
INPUT = [f"{CLIENT}/ability", f"{CLIENT}/AbilityClientInput.java", f"{CLIENT}/AnatomicaKeyMappings.java", f"{INTERNAL}/runtime/AbilityServerHandler.java",
         f"{INTERNAL}/network", f"{CORE}/ability", f"{CORE}/radial"]
SETTINGS = f"{CLIENT}/AnatomicaClientConfig.java"
LOOKS = [f"{CLIENT}/render", f"{CLIENT}/AnatomicaArmorLayer.java", f"{CLIENT}/MissingPartsClientRenderer.java", f"{CLIENT}/SkinCache.java", SETTINGS]
EFFECTS = "data get entity Slim active_effects"


def face_to_face(t):
    t.rcon("tp Slim 8.5 -60 8.5 0 0", "tp Wide 8.5 -60 11.3")
    wide = t.client("Wide")
    wide.aim(8.5, -59, 8.5)
    return wide


@scenario("hud-radial-zoom", covers=INPUT, needs=["client"], source="docs/SPEC.md 8.3")
def hotkeys_with_modifiers(t):
    """Ctrl+E can be a hotkey and does not open the inventory. W cannot be one. A hotkey works while sneaking, and a right click in the menu removes it."""
    with test_implants(t):
        slim = t.client("Slim")
        install(t, "Slim", "anatomica_example:drive_arm", "left_arm")
        t.rcon("clear Slim")
        slim.input("key:1 sleep:0.5 down:r sleep:0.4 move:0,-140 sleep:0.3 key:w sleep:0.3")
        body(t, "Slim", "Hotkeys: <none>")
        slim.input("down:Control_L key:e up:Control_L sleep:0.3 up:r sleep:0.3")
        body(t, "Slim", r"Hotkeys: .*ctrl\+e=anatomica_example:overdrive")
        seen = t.rcon(EFFECTS)
        t.check("assigning uses nothing", "strength" not in seen, seen)
        slim.input("down:Control_L key:e up:Control_L sleep:0.3")
        t.expect("minecraft:strength", EFFECTS)
        slim.input("key:3 sleep:0.3")  # with an open inventory this would not change the slot
        t.expect(": 2$", "data get entity Slim SelectedItemSlot")
        t.rcon('execute as Slim run anatomica ability bind h "anatomica:left_arm" anatomica_example:overdrive', "effect clear Slim")
        slim.input("sleep:1.2 down:Shift_L sleep:0.3 key:h sleep:0.2 up:Shift_L")
        t.expect("minecraft:strength", EFFECTS)
        slim.input("down:r sleep:0.4 move:0,-140 sleep:0.3 click:3 sleep:0.3 up:r")
        body(t, "Slim", "Hotkeys: <none>")


@scenario("hud-radial-zoom", covers=[*INPUT, SETTINGS], proves=["config:radial"], needs=["client"], source="docs/SPEC.md 8.3, 14.4")
def the_menu_as_a_switch(t):
    """With the settings TOGGLE and two entries per page the menu stays open after one press, the wheel turns pages, and a left click uses an entry and closes it."""
    with test_implants(t), settings(t, "Slim", mode="TOGGLE", entries_per_page=2):
        slim = t.client("Slim")
        install(t, "Slim", "playtest:switchboard", "head#left_brow")
        t.rcon("clear Slim")
        slim.input("sleep:0.5 key:r sleep:0.5")
        slim.shot("menu_page_1", "the ability menu is open with two entries, one above and one below the middle, and a line below it that says page 1 of 2")
        slim.input("click:5 sleep:0.4")
        slim.shot("menu_page_2", "the ability menu with only one entry, above the middle, and page 2 of 2")
        slim.input("move:0,-140 sleep:0.3 click:1 sleep:0.4")
        t.expect("minecraft:(luck|haste|jump_boost)", EFFECTS)
        slim.input("key:4 sleep:0.3")
        t.expect(": 3$", "data get entity Slim SelectedItemSlot")
        slim.shot("menu_closed", "a normal view without the ability menu")


@scenario("hud-radial-zoom", covers=[f"{CLIENT}/hud", f"{CORE}/hud", SETTINGS], proves=["config:hud"], needs=["client"], source="docs/SPEC.md 13.1, 14.4")
def the_hud_follows_its_settings(t):
    """The HUD can move to the bottom right corner, stay silent about implants that stop working, or be switched off."""
    with test_implants(t):
        slim = t.client("Slim")
        install(t, "Slim", "anatomica_example:drive_arm", "left_arm")
        t.rcon("clear Slim", 'execute as Slim run anatomica ability bind h "anatomica:left_arm" anatomica_example:overdrive')
        with settings(t, "Slim", anchor="BOTTOM_RIGHT", notify_inactive=False):
            t.rcon('anatomica disable "anatomica:left_arm" 400 Slim')
            slim.input("sleep:0.6")
            slim.shot("hud_corner", "bottom right corner: '[H] Overdrive' marked as inactive and a charge bar, not over hotbar or food; top left is empty; no message that the arm stopped working")
        with settings(t, "Slim", enabled=False):
            slim.shot("hud_off", "a normal view with hearts and hotbar, but neither Overdrive nor a charge bar in any corner")


@scenario("deficits-death-corpse", covers=[f"{CLIENT}/DeficitClient.java", SETTINGS], proves=["config:auto_main_arm", "config:grace_vignette"], needs=["client"], source="docs/SPEC.md 9.3, 9.7, 14.4")
def warnings_and_arms_follow_the_settings(t):
    """Without the red pulse the countdown is still readable. Without the automatic change of the main arm the item stays on the right."""
    slim = t.client("Slim")
    with settings(t, "Slim", grace_vignette=False, auto_main_arm=False):
        lose(t, "Slim", "heart")
        slim.input("sleep:2")
        for shot in ("calm_warning_1", "calm_warning_2"):  # half a pulse apart
            slim.shot(shot, "text above the hotbar: 'Vital failure in N s'; the view is not tinted red")
            slim.input("sleep:0.4")
        t.rcon("anatomica reset Slim", "item replace entity Slim hotbar.0 with diamond_sword")
        lose(t, "Slim", "right_arm")
        slim.input("key:1 sleep:1")
        slim.shot("no_swap", "first person: the diamond sword is on the right side of the view as before, none on the left")


@scenario("visible-implants", covers=LOOKS, proves=["config:rendering"], needs=["client"], source="docs/SPEC.md 11.4, 14.4")
def a_transplanted_arm_keeps_its_skin(t):
    """Another player's arm keeps that player's skin and is attached by a right click. Two settings switch foreign skins and golden boxes off."""
    with test_implants(t):
        wide = face_to_face(t)
        slim = t.client("Slim")
        donor = re.search(r"\[I;[^]]*\]", t.rcon("data get entity Wide UUID"))[0]
        lose(t, "Slim", "left_arm")
        t.rcon('item replace entity Slim hotbar.0 with anatomica:body_part[anatomica:body_part="anatomica:left_arm",'
               f'anatomica:origin={{type:"player",uuid:{donor},name:"Wide"}}]')
        slim.input("key:1 sleep:0.4 click:3 sleep:0.4")
        body(t, "Slim", "left_arm=natural")
        t.sleep(1.5)
        wide.shot("foreign_arm", "another player from the front: the arm on the right of the picture has a different sleeve and skin than the other arm")
        install(t, "Slim", "playtest:metal_arm", "right_arm")
        t.rcon("clear Slim")
        with settings(t, "Wide", render_foreign_skins=False, render_attachments=False):
            wide.shot("foreign_arm_off", "the arm on the right has the same sleeve and skin as the body; the arm on the left is plain grey without a golden box")


@scenario("deficits-death-corpse", covers=[f"{CLIENT}/DeficitClient.java"], needs=["client"], source="docs/SPEC.md 9.10")
def f1_hides_the_darkness(t):
    """F1 hides the black half together with the rest of the HUD."""
    slim = t.client("Slim")
    lose(t, "Slim", "left_eye")
    try:
        slim.input("sleep:0.5 key:F1 sleep:0.5")
        slim.shot("eye_f1", "a normal view without any black area, without hearts and hotbar")
    finally:
        slim.input("key:F1 sleep:0.3")


@scenario("deficits-death-corpse", covers=[f"{CLIENT}/DeficitClient.java"], needs=["client"], source="docs/SPEC.md 9.10")
def darkness_in_third_person(t):
    """The black half also covers the view in third person."""
    slim = t.client("Slim")
    lose(t, "Slim", "left_eye")
    try:
        slim.input("key:F5 sleep:0.7")
        slim.shot("eye_third_person", "the left half is black; the right half shows the player from behind in third person; hearts are visible")
    finally:
        slim.input("key:F5 sleep:0.1 key:F5 sleep:0.3")


@scenario("hud-radial-zoom", covers=[f"{CLIENT}/ability", f"{CORE}/view"], needs=["client"], source="docs/SPEC.md 8.6")
def an_eye_that_narrows_the_view(t):
    """An implant with a field of view of one half makes everything look about twice as large, without a key."""
    with test_implants(t):
        slim = t.client("Slim")
        t.rcon("setblock 0 -59 20 gold_block", "tp Slim 0.5 -60 0.5 0 0")
        slim.input("key:1 sleep:0.6")
        slim.shot("fov_normal", "a small gold block in the middle of a normal view")
        install(t, "Slim", "playtest:narrow_eye", "left_eye")
        t.rcon("clear Slim")
        slim.input("sleep:1.5")
        slim.shot("fov_narrow", "the gold block about twice as large, no dark edges; the left half of the view is not black")


@scenario("effects-resources-time", covers=INPUT, needs=["client"], source="docs/SPEC.md 8.3")
def abilities_on_sneaking_and_attacking(t):
    """An ability starts on a double sneak or on an attack, and not on a single sneak."""
    with test_implants(t):
        slim = t.client("Slim")
        install(t, "Slim", "playtest:reflexes", "head#left_brow")
        t.rcon("clear Slim")
        slim.input("sleep:0.4 key:Shift_L sleep:1")
        seen = t.rcon(EFFECTS)
        t.check("a single sneak does nothing", "haste" not in seen, seen)
        slim.input("key:Shift_L sleep:0.1 key:Shift_L sleep:0.3")  # a shorter gap can fall inside one server tick
        t.expect("minecraft:haste", EFFECTS)
        t.rcon("tp Slim 8.5 -60 8.5 0 0", "summon cow 8.5 -60 10.5 {NoAI:1b,Silent:1b}")
        slim.aim(8.5, -59.2, 10.5)
        slim.input("sleep:0.5")
        seen = t.rcon(EFFECTS)
        t.check("nothing before the attack", "invisibility" not in seen, seen)
        slim.input("click:1")
        t.expect("minecraft:invisibility", EFFECTS)


@scenario("effects-resources-time", covers=INPUT, needs=["client"], source="docs/SPEC.md 8.3")
def an_ability_on_a_second_jump(t):
    """An ability for a jump in mid-air starts when a player presses jump again in the air, and not when they jump off the ground."""
    with test_implants(t):
        slim = t.client("Slim")
        install(t, "Slim", "playtest:reflexes", "head#left_brow")
        t.rcon("clear Slim")
        slim.input("sleep:0.4")
        t.expect(": 1b$", "data get entity Slim OnGround")
        slim.input("key:space sleep:1.2")
        seen = t.rcon(EFFECTS)
        t.check("a jump off the ground does nothing", "luck" not in seen, seen)
        slim.input("key:space sleep:0.1 key:space sleep:0.8")
        t.expect("minecraft:luck", EFFECTS)


@scenario("visible-implants", covers=LOOKS, needs=["client"], source="docs/SPEC.md 11.1, 11.3")
def armor_and_boxes_fit_the_body(t):
    """A sleeve disappears with its arm, armor of lost legs goes to the inventory, and a box modelled for the right arm is mirrored on the left one."""
    with test_implants(t):
        wide = face_to_face(t)
        t.rcon(*(f"item replace entity Slim armor.{slot} with diamond_{item}" for slot, item in
                 (("chest", "chestplate"), ("legs", "leggings"), ("feet", "boots"))))
        lose(t, "Slim", "left_arm")
        t.sleep(1.5)
        wide.shot("armor_sleeve", "another player from the front in diamond armor: on the right of the picture there is neither an arm nor an armor sleeve; the other arm has its sleeve")
        lose(t, "Slim", "left_leg", "right_leg")
        t.expect("diamond_leggings.*diamond_boots|diamond_boots.*diamond_leggings", "data get entity Slim Inventory")
        for slot in (100, 101):
            t.expect("Found no elements", f"data get entity Slim Inventory[{{Slot:{slot}b}}]")
        t.rcon("anatomica reset Slim", "clear Slim")
        install(t, "Slim", "playtest:pegged_arm", "left_arm")
        install(t, "Slim", "playtest:pegged_arm", "right_arm")
        t.rcon("clear Slim")
        t.sleep(1.5)
        wide.shot("mirrored_boxes", "another player from the front: a golden box sticks out on the outer side of each arm, none points to the body")


@scenario("mob-bodies", covers=[*LOOKS, f"{INTERNAL}/mob"], needs=["client"], source="docs/SPEC.md 10, 11.8")
def a_legless_mob_is_low(t):
    """A husk that spawns without legs stands with its body on the ground, and is lower than one with legs."""
    with test_implants(t):
        wide = t.client("Wide")
        husk = "@e[type=husk,limit=1]"
        t.rcon("summon husk 8.5 -60 8.5", f"data merge entity {husk} {{IsBaby:0b,NoAI:1b,Rotation:[0f,0f]}}", "tp Wide 8.5 -60 11.3")
        body(t, husk, "left_leg=missing.*right_leg=missing")
        wide.aim(8.5, -59, 8.5)
        wide.input("sleep:1.5")
        wide.shot("legless_husk", "a husk without legs: its torso touches the grass, it does not float and is not sunk into the ground")
        # 1.95 blocks * 20/32 = 1.22: a point 1.4 above the ground is inside a whole husk, not in this one.
        t.expect("Test failed", "execute positioned 8.5 -58.6 8.5 if entity @e[type=husk,dx=0,dy=0,dz=0]")
        t.expect("Test passed", "execute positioned 8.5 -59.2 8.5 if entity @e[type=husk,dx=0,dy=0,dz=0]")
