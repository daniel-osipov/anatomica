#!/usr/bin/env python3
"""Tests for the Spike 13 residue scanner (NBT, Anvil region files, options.txt)."""

from pathlib import Path
import gzip
import struct
import sys
import tempfile
import unittest
import zlib

sys.path.insert(0, str(Path(__file__).resolve().parent))

import spike13  # noqa: E402


def _name(text: str) -> bytes:
    raw = text.encode("utf-8")
    return struct.pack(">H", len(raw)) + raw


def _string_tag(key: str, value: str) -> bytes:
    return b"\x08" + _name(key) + _name(value)


def _compound(key: str, body: bytes) -> bytes:
    return b"\x0a" + _name(key) + body + b"\x00"


def _sample_root() -> bytes:
    """Root compound with an attachment key, a list item ID, a control value, a foreign-namespace value and an int array."""
    attachments = _compound("neoforge:attachments", _compound("anatomica:body", b""))
    item = _string_tag("id", "anatomica:implant") + b"\x00"
    inventory = b"\x09" + _name("Inventory") + b"\x0a" + struct.pack(">i", 1) + item
    keep = _string_tag("keep", "minecraft:stone")
    other = _string_tag("note", "anatomica_example:battery")
    ints = b"\x0b" + _name("UUID") + struct.pack(">i", 4) + struct.pack(">4i", 1, 2, 3, 4)
    return _compound("", attachments + inventory + keep + other + ints)


class NbtScanTest(unittest.TestCase):

    def test_finds_namespaced_keys_and_values_with_paths(self) -> None:
        hits = spike13.scan_nbt(_sample_root())
        self.assertIn(("neoforge:attachments/anatomica:body", "key"), hits)
        self.assertIn(("Inventory[0]/id", "anatomica:implant"), hits)
        self.assertIn(("note", "anatomica_example:battery"), hits)
        self.assertNotIn(("keep", "minecraft:stone"), hits)

    def test_clean_nbt_has_no_hits(self) -> None:
        clean = _compound("", _string_tag("id", "minecraft:stone"))
        self.assertEqual([], spike13.scan_nbt(clean))

    def test_scans_gzip_dat_and_anvil_region_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            world = Path(tmp)
            (world / "playerdata").mkdir()
            (world / "playerdata" / "p.dat").write_bytes(gzip.compress(_sample_root()))

            chunk = zlib.compress(_sample_root())
            header = bytearray(8192)
            header[0:4] = struct.pack(">I", (2 << 8) | 1)  # offset sector 2, 1 sector
            payload = struct.pack(">IB", len(chunk) + 1, 2) + chunk
            payload += b"\x00" * (4096 - len(payload) % 4096)
            (world / "entities").mkdir()
            (world / "entities" / "r.0.0.mca").write_bytes(bytes(header) + payload)

            report = spike13.scan_world(world)
            self.assertIn("playerdata/p.dat", report)
            self.assertIn("entities/r.0.0.mca", report)
            self.assertIn(("chunk 0/neoforge:attachments/anatomica:body", "key"), report["entities/r.0.0.mca"])

    def test_empty_region_file_is_clean_and_truncated_one_is_reported(self) -> None:
        self.assertEqual([], spike13.scan_region(b""))
        with tempfile.TemporaryDirectory() as tmp:
            world = Path(tmp)
            (world / "region").mkdir()
            (world / "region" / "r.0.0.mca").write_bytes(b"\x00" * 100)
            report = spike13.scan_world(world)
            self.assertEqual("<file>", report["region/r.0.0.mca"][0][0])
            self.assertIn("UNREADABLE", report["region/r.0.0.mca"][0][1])

    def test_options_lines_mentioning_anatomica(self) -> None:
        text = "version:3955\nkey_key.anatomica.ability_1:key.keyboard.z\nfov:0.0\n"
        self.assertEqual(["key_key.anatomica.ability_1:key.keyboard.z"], spike13.scan_options(text))


if __name__ == "__main__":
    unittest.main()
