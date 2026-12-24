"""A datapack for scenarios: the server runs without the example mod, so it needs implants of its own."""
from contextlib import contextmanager
import json
import re
import shutil

FILES = {
    # In the example mod's namespace, because the clients have its key for the ability anatomica_example:overdrive.
    "anatomica_example/anatomica/implant/drive_arm": {
        "kind": "replacement", "targets": ["anatomica:left_arm", "anatomica:right_arm"],
        "effects": {"overdrive": {
            "type": "anatomica:active_ability", "input": "keybind", "cooldown": 20,
            "actions": {"press": {"type": "anatomica:apply_mob_effect", "effect": "minecraft:strength", "duration": 1200}},
            "on_release": {"release": {"type": "anatomica:apply_mob_effect", "effect": "minecraft:glowing", "duration": 1200}}}}},
    "playtest/anatomica/slot_category/brow": {},
    "playtest/anatomica/body_patches/head": {"parts": {"anatomica:head": {"slots": {
        "left_brow": {"category": "playtest:brow", "side": "left"}, "right_brow": {"category": "playtest:brow", "side": "right"}}}}},
    "playtest/anatomica/implant/blinder": {
        "kind": "extension", "slot_categories": ["playtest:brow"], "effects": {"dark": {"type": "anatomica:cover_sight"}}},
    "playtest/anatomica/implant/spider_eye": {
        "kind": "replacement", "targets": ["anatomica:left_eye", "anatomica:right_eye"], "attach_on_use": True,
        "items": ["minecraft:spider_eye"], "item": "minecraft:spider_eye"},
    "playtest/anatomica/implant/lantern": {
        "kind": "extension", "slot_categories": ["playtest:brow"], "attach_on_use": True, "items": ["minecraft:glowstone_dust"],
        "item": "minecraft:glowstone_dust",
        "maturation": {"growth": {"clock": "world_time", "duration": 1000000, "stages": [500000, 1000000]}},
        "effects": {
            "shine": {"type": "anatomica:mob_effect", "effect": "minecraft:glowing"},
            "light": {"type": "anatomica:active_ability", "mode": "toggle", "initially": "off", "controls": ["shine"]}}},
    "anatomica/tags/item/attach_on_use": {"values": ["anatomica:body_part"]},
    "playtest/anatomica/resource/charge": {"mode": "pool", "base_max": 20, "base_regen_per_tick": 0, "initial": "max", "hud": "always"},
    "playtest/anatomica/implant/metal_arm": {
        "kind": "replacement", "targets": ["anatomica:left_arm", "anatomica:right_arm"],
        "visual": {"texture": "anatomica:textures/entity/placeholder_limb.png", "outer_layer": False, "cuboids": {"box": {
            "from": [-3, 5, -2.5], "size": [6, 4, 5], "texture": "minecraft:textures/block/gold_block.png", "texture_size": [16, 16],
            "inflate": 0.25, "center": True}}}},
    "playtest/anatomica/implant/zoom_eye": {
        "kind": "replacement", "targets": ["anatomica:left_eye", "anatomica:right_eye"],
        "effects": {"zoom": {"type": "anatomica:zoom", "levels": [0.5, 0.25], "overlay": "vignette"}}},
    "playtest/anatomica/implant/hologram": {
        "kind": "extension", "slot_categories": ["playtest:brow"], "effects": {
            "projection": {"type": "anatomica:conceal", "parts": ["anatomica:left_arm"], "implants": ["playtest:metal_arm"], "show_as": "natural"},
            "switch": {"type": "anatomica:active_ability", "mode": "toggle", "initially": "off", "controls": ["projection"]}}},
    "playtest/anatomica/implant/narrow_eye": {
        "kind": "replacement", "targets": ["anatomica:left_eye"], "effects": {"narrow": {"type": "anatomica:fov", "multiplier": 0.5}}},
    "playtest/anatomica/implant/reflexes": {
        "kind": "extension", "slot_categories": ["playtest:brow"], "effects": {name: {
            "type": "anatomica:active_ability", "input": name, "cooldown": 20,
            "actions": {"go": {"type": "anatomica:apply_mob_effect", "effect": f"minecraft:{effect}", "duration": 1200}}}
            for name, effect in (("mid_air_jump", "luck"), ("double_sneak", "haste"), ("attack", "invisibility"))}},
    "playtest/anatomica/implant/switchboard": {
        "kind": "extension", "slot_categories": ["playtest:brow"], "effects": {name: {
            "type": "anatomica:active_ability", "input": "keybind", "cooldown": 20,
            "actions": {"go": {"type": "anatomica:apply_mob_effect", "effect": f"minecraft:{effect}", "duration": 1200}}}
            for name, effect in (("one", "luck"), ("three", "haste"), ("two", "jump_boost"))}},
    "playtest/anatomica/implant/pegged_arm": {
        "kind": "replacement", "targets": ["anatomica:left_arm", "anatomica:right_arm"],
        "visual": {"cuboids": {"peg": {"from": [-7, 5, -2], "size": [4, 4, 4], "texture": "minecraft:textures/block/gold_block.png",
                                       "texture_size": [16, 16], "mirror": True}}}},
    "playtest/anatomica/mob_loadout/legless_husk": {
        "entities": ["minecraft:husk"], "chance": 1.0, "sets": [
            {"weight": 1, "missing": ["anatomica:left_leg", "anatomica:right_leg"], "implants": []}]},
    "playtest/anatomica/mob_loadout/metal_zombie": {
        "entities": ["minecraft:zombie"], "chance": 1.0, "sets": [
            {"weight": 1, "missing": ["anatomica:right_arm"], "implants": [{"id": "playtest:metal_arm", "part": "anatomica:left_arm"}]}]},
}
CORPSES = {"playtest/anatomica/corpse": {"enabled": True}}
LAST = "anatomica data dump implant playtest:spider_eye"


@contextmanager
def test_implants(t, corpses=False):
    pack = t.game.server_dir / "world" / "datapacks" / "playtest"
    for name, content in (FILES | (CORPSES if corpses else {})).items():
        file = pack / "data" / f"{name}.json"
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(json.dumps(content))
    (pack / "pack.mcmeta").write_text(json.dumps({"pack": {"pack_format": 48, "description": "Anatomica scenarios"}}))
    try:
        t.rcon("reload")
        t.expect("attach_on_use", LAST)
        yield
    finally:
        t.rcon("anatomica reset Slim", "anatomica corpse clear")
        shutil.rmtree(pack)
        t.rcon("reload")
        t.expect("Unknown|unknown|No ", LAST)


@contextmanager
def settings(t, name, **values):
    """Changes lines of a client's anatomica-client.toml, as an editor would. The running game reads the file again."""
    file = t.game.client_dir(name) / "config" / "anatomica-client.toml"
    before = text = file.read_text()
    for key, value in values.items():
        text, found = re.subn(rf"(?m)^(\s*{key} = ).*$", lambda line: line[1] + json.dumps(value), text)
        t.check(f"the setting {key} exists", found == 1, before)
    log = t.game.client_dir(name) / "logs" / "latest.log"
    t.log(f"settings of {name}: {values}; {log}")
    file.write_text(text)
    t.sleep(2.5)  # the game looks at the file about once per second
    try:
        yield
    finally:
        file.write_text(before)
        t.sleep(2.5)


def install(t, name, implant, place):
    t.rcon(f'execute as {name} run anatomica install {implant} "anatomica:{place}"')


def lose(t, name, *parts):
    t.rcon(*(f"anatomica set anatomica:{part} missing {name}" for part in parts))


def body(t, name, pattern):
    return t.expect(pattern, f"anatomica inspect {name}")


def number(t, name, path):
    """The value of one number in the data of a player or an entity."""
    return float(re.search(r"(-?[\d.]+)[a-z]?$", t.rcon(f"data get entity {name} {path}").strip())[1])


def game_time(t):
    return int(t.rcon("time query gametime").split()[-1])
