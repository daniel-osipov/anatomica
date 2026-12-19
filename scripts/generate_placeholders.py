#!/usr/bin/env python3
"""Generate minimal placeholder PNG textures for Anatomica (Spec 2: no hand-authored art assets)."""

import struct
import zlib
from collections.abc import Callable
from pathlib import Path


Rgba = tuple[int, int, int, int]


def write_png(path: Path, width: int, height: int, pixel: Rgba | Callable[[int, int], Rgba],
              border_rgba: Rgba | None = None) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    raw = bytearray()
    for y in range(height):
        raw.append(0)  # filter type 0 (None)
        for x in range(width):
            is_border = border_rgba is not None and (x == 0 or y == 0 or x == width - 1 or y == height - 1)
            r, g, b, a = border_rgba if is_border else pixel(x, y) if callable(pixel) else pixel
            raw.extend((r, g, b, a))

    def chunk(tag: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)  # 8-bit RGBA
    idat = zlib.compress(bytes(raw), level=9)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", idat) + chunk(b"IEND", b"")
    path.write_bytes(png)


def muscle(x: int, y: int) -> Rgba:
    """Wavy vertical muscle fibers with pale tendon strands. Fills the whole skin layout (Spec 11.7)."""
    fiber = x + (0, 0, 1, 1, 2, 2, 1, 1)[y // 2 % 8]
    if fiber % 16 == 5 and y % 16 < 10:
        return 188, 128, 118, 255
    shade = (0, 16, 26, 12)[fiber % 4] - (fiber // 4) % 2 * 8
    return 138 + shade, 38 + shade // 2, 38 + shade // 2, 255


def main() -> None:
    textures_root = Path(__file__).resolve().parent.parent / "neoforge/src/main/resources/assets/anatomica/textures"
    write_png(textures_root / "entity/placeholder_limb.png", 64, 64, (136, 136, 136, 255))
    write_png(textures_root / "entity/placeholder_attachment.png", 16, 16, (96, 104, 112, 255), (48, 52, 56, 255))
    write_png(textures_root / "entity/skinless.png", 64, 64, muscle)
    write_png(textures_root / "item/placeholder_implant.png", 16, 16, (136, 136, 136, 255), (72, 72, 72, 255))
    write_png(textures_root / "item/placeholder_organ.png", 16, 16, (170, 128, 128, 255), (96, 68, 68, 255))
    print(f"Generated placeholder textures under {textures_root}")


if __name__ == "__main__":
    main()
