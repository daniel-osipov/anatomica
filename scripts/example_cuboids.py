#!/usr/bin/env python3
"""Put the worn art of the example mod into its implant JSON.

The originals are Blockbench files in example/art/model, drawn on a player's RIGHT arm, which is what "mirror" expects.
This writes their texture and replaces the "cuboids" block of the implant. Boxes drawn by ExampleClient are left out.
"""
import base64
import json
import re
from pathlib import Path

EXAMPLE = Path(__file__).resolve().parent.parent / "example"
RESOURCES = EXAMPLE / "src/main/resources"
RENAMED = {"cuff": "housing"}
DRAWN_IN_JAVA = {"blade", "tip"}
# Where the right arm's bone is in Blockbench: its middle (wide arm) along x, its joint along y.
ARM_MIDDLE_X, ARM_JOINT_Y = 6, 22


def number(value: float) -> float | int:
    value = round(value, 4)
    return int(value) if value == int(value) else value


def cuboid(element: dict, texture: str, size: list[int]) -> dict:
    (x0, y0, z0), (x1, y1, z1) = element["from"], element["to"]
    box = {
        # Blockbench looks at the player: x is mirrored and y points up.
        "from": [number(v) for v in (ARM_MIDDLE_X - x1, ARM_JOINT_Y - y1, z0)],
        "size": [number(v) for v in (x1 - x0, y1 - y0, z1 - z0)],
        "uv": element["uv_offset"],
        "texture": texture,
        "texture_size": size,
    }
    if element.get("inflate"):
        box["inflate"] = number(element["inflate"])
    return box | {"center": True, "mirror": True}


def install(name: str) -> None:
    model = json.loads((EXAMPLE / f"art/model/{name}.bbmodel").read_text())
    path = RESOURCES / f"assets/anatomica_example/textures/entity/{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(base64.b64decode(model["textures"][0]["source"].split(",", 1)[1]))

    size = [model["resolution"]["width"], model["resolution"]["height"]]
    texture = f"anatomica_example:textures/entity/{name}.png"
    boxes = [(RENAMED.get(e["name"], e["name"]), cuboid(e, texture, size)) for e in model["elements"]
             if e["name"] not in DRAWN_IN_JAVA]
    lines = ",\n".join(f'      "{key}": {json.dumps(box)[:-1].replace("{", "{ ", 1)} }}' for key, box in boxes)
    target = RESOURCES / f"data/anatomica_example/anatomica/implant/{name}.json"
    text, count = re.subn(r'    "cuboids": \{.*?\n    \}', lambda _: f'    "cuboids": {{\n{lines}\n    }}',
                          target.read_text(), flags=re.S)
    if count != 1:
        raise SystemExit(f'{target} needs exactly one "cuboids" block in "visual"')
    target.write_text(text)


if __name__ == "__main__":
    for implant in ("cyber_arm", "arm_blade"):
        install(implant)
