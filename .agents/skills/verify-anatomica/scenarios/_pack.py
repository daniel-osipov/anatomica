"""A datapack for scenarios: the server runs without the example mod, so it needs implants of its own."""
from contextlib import contextmanager
import json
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
    "anatomica/tags/item/attach_on_use": {"values": ["anatomica:body_part"]},
}
LAST = "anatomica data dump implant playtest:spider_eye"


@contextmanager
def test_implants(t):
    pack = t.game.server_dir / "world" / "datapacks" / "playtest"
    for name, content in FILES.items():
        file = pack / "data" / f"{name}.json"
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(json.dumps(content))
    (pack / "pack.mcmeta").write_text(json.dumps({"pack": {"pack_format": 48, "description": "Anatomica scenarios"}}))
    try:
        t.rcon("reload")
        t.expect("attach_on_use", LAST)
        yield
    finally:
        t.rcon("anatomica reset Slim")
        shutil.rmtree(pack)
        t.rcon("reload")
        t.expect("Unknown|unknown|No ", LAST)


def install(t, name, implant, place):
    t.rcon(f'execute as {name} run anatomica install {implant} "anatomica:{place}"')
