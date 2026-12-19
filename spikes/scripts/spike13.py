#!/usr/bin/env python3
"""Spike 13 (uninstallation) helper: seed-pack install, per-stage evidence snapshots, residue scan.

Stages share the client game directory ``spikes/run-uninstall`` (Gradle runs ``spike13Full``,
``spike13NoExample``, ``spike13Vanilla``). Stdlib only.
"""
import argparse
import gzip
import re
import shutil
import struct
import sys
import zlib
from pathlib import Path

SPIKES = Path(__file__).resolve().parent.parent
GAME_DIR = SPIKES / "run-uninstall"
PACK_SRC = SPIKES / "spike13" / "datapack"
EVIDENCE = GAME_DIR / "spike13-evidence"
NAMESPACES = ("anatomica:", "anatomica_example:", "anatomica_spikes:")
OWN_PACK = "spike13"

# NBT tag ids
END, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTE_ARRAY, STRING, LIST, COMPOUND, INT_ARRAY, LONG_ARRAY = range(13)
_FIXED = {BYTE: 1, SHORT: 2, INT: 4, LONG: 8, FLOAT: 4, DOUBLE: 8}
_ARRAY_ELEMENT = {BYTE_ARRAY: 1, INT_ARRAY: 4, LONG_ARRAY: 8}


def _namespaced(text: str) -> bool:
    return text.startswith(NAMESPACES)


class _Reader:
    def __init__(self, data: bytes):
        self.data = data
        self.pos = 0

    def take(self, n: int) -> bytes:
        chunk = self.data[self.pos:self.pos + n]
        if len(chunk) != n:
            raise ValueError("truncated NBT")
        self.pos += n
        return chunk

    def unpack(self, fmt: str):
        return struct.unpack(fmt, self.take(struct.calcsize(fmt)))[0]

    def string(self) -> str:
        return self.take(self.unpack(">H")).decode("utf-8", "replace")


def _walk(reader: _Reader, tag: int, path: str, hits: list) -> None:
    if tag in _FIXED:
        reader.take(_FIXED[tag])
    elif tag in _ARRAY_ELEMENT:
        reader.take(reader.unpack(">i") * _ARRAY_ELEMENT[tag])
    elif tag == STRING:
        value = reader.string()
        if _namespaced(value):
            hits.append((path, value))
    elif tag == LIST:
        element = reader.unpack(">B")
        for i in range(reader.unpack(">i")):
            _walk(reader, element, f"{path}[{i}]", hits)
    elif tag == COMPOUND:
        while True:
            child = reader.unpack(">B")
            if child == END:
                return
            key = reader.string()
            child_path = f"{path}/{key}" if path else key
            if _namespaced(key):
                hits.append((child_path, "key"))
            _walk(reader, child, child_path, hits)
    else:
        raise ValueError(f"unknown NBT tag {tag} at {path!r}")


def scan_nbt(data: bytes, prefix: str = "") -> list:
    """Return (path, value-or-'key') for every namespaced key or string value in an uncompressed NBT root."""
    reader = _Reader(data)
    tag = reader.unpack(">B")
    reader.string()  # root name
    hits: list = []
    _walk(reader, tag, prefix, hits)
    return hits


def scan_region(data: bytes) -> list:
    if not data:
        return []  # Minecraft leaves 0-byte region files for regions with no saved chunks
    if len(data) < 8192:
        raise ValueError(f"truncated region header ({len(data)} bytes)")
    hits: list = []
    for index in range(1024):
        entry = struct.unpack(">I", data[index * 4:index * 4 + 4])[0]
        offset, sectors = entry >> 8, entry & 0xFF
        if offset == 0 or sectors == 0:
            continue
        start = offset * 4096
        length, compression = struct.unpack(">IB", data[start:start + 5])
        payload = data[start + 5:start + 4 + length]
        if compression == 1:
            raw = gzip.decompress(payload)
        elif compression == 2:
            raw = zlib.decompress(payload)
        elif compression == 3:
            raw = payload
        else:
            hits.append((f"chunk {index}", f"UNSCANNED compression {compression}"))
            continue
        hits.extend(scan_nbt(raw, f"chunk {index}"))
    return hits


def scan_world(world: Path) -> dict:
    """Map world-relative file path -> hits, for every .dat/.dat_old/.mca file with hits (own seed pack excluded)."""
    report = {}
    for file in sorted(world.rglob("*")):
        rel = file.relative_to(world).as_posix()
        if not file.is_file() or rel.startswith(f"datapacks/{OWN_PACK}"):
            continue
        try:
            if file.suffix == ".mca":
                hits = scan_region(file.read_bytes())
            elif file.suffix in (".dat", ".dat_old"):
                hits = scan_nbt(gzip.decompress(file.read_bytes()))
            elif file.suffix in (".toml", ".json", ".txt", ".mcfunction"):
                hits = [(f"line {n}", line.strip())
                        for n, line in enumerate(file.read_text("utf-8", "replace").splitlines(), 1)
                        if "anatomica" in line]
            else:
                continue
        except (OSError, ValueError, EOFError, struct.error, zlib.error, gzip.BadGzipFile) as e:
            hits = [("<file>", f"UNREADABLE: {e}")]
        if hits:
            report[rel] = hits
    return report


def scan_options(text: str) -> list:
    return [line for line in text.splitlines() if "anatomica" in line]


def _chat_blocks(log: str) -> list:
    """Return the client-logged chat messages (multi-line) from a latest.log."""
    blocks, current = [], None
    for line in log.splitlines():
        m = re.search(r"\[CHAT\] (.*)$", line)
        if m:
            current = [m.group(1)]
            blocks.append(current)
        elif current is not None and not re.match(r"^\[\d", line):
            current.append(line)
        else:
            current = None
    return ["\n".join(b) for b in blocks]


def cmd_install_pack(world: str) -> int:
    target = GAME_DIR / "saves" / world / "datapacks" / OWN_PACK
    if not target.parent.parent.is_dir():
        print(f"World not found: {target.parent.parent} (create it in the spike13Full client first)")
        return 1
    shutil.rmtree(target, ignore_errors=True)
    shutil.copytree(PACK_SRC, target)
    print(f"Installed seed pack into {target}. Run /reload in game.")
    return 0


def cmd_snapshot(stage: str, world: str) -> int:
    EVIDENCE.mkdir(parents=True, exist_ok=True)
    out = []
    log = GAME_DIR / "logs" / "latest.log"
    if log.is_file():
        text = log.read_text("utf-8", "replace")
        (EVIDENCE / f"{stage}.log").write_text(text, "utf-8")
        chats = [b for b in _chat_blocks(text) if "anatomica" in b.lower() or "Body" in b]
        (EVIDENCE / f"{stage}-chat.txt").write_text("\n---\n".join(chats) + "\n", "utf-8")
        notable = [l for l in text.splitlines()
                   if re.search(r"anatomica|unknown|Skipping|Failed to|Exception|ERROR", l, re.I)]
        (EVIDENCE / f"{stage}-notable.txt").write_text("\n".join(notable) + "\n", "utf-8")
        out.append(f"log: {len(chats)} chat blocks, {len(notable)} notable lines")
    options = GAME_DIR / "options.txt"
    if options.is_file():
        shutil.copy(options, EVIDENCE / f"{stage}-options.txt")
        out.append(f"options.txt anatomica lines: {scan_options(options.read_text('utf-8', 'replace'))}")
    config_hits = sorted(p.relative_to(GAME_DIR).as_posix() for p in (GAME_DIR / "config").glob("*anatomica*"))
    out.append(f"config files: {config_hits}")
    world_dir = GAME_DIR / "saves" / world
    if world_dir.is_dir():
        report = scan_world(world_dir)
        lines = [f"{f}: {path} = {value}" for f, hits in report.items() for path, value in hits]
        (EVIDENCE / f"{stage}-scan.txt").write_text("\n".join(lines) + "\n", "utf-8")
        out.append(f"world residue: {len(lines)} hits in {len(report)} files")
        out.extend(f"  {f}: {len(h)}" for f, h in report.items())
    (EVIDENCE / f"{stage}-summary.txt").write_text("\n".join(out) + "\n", "utf-8")
    print("\n".join(out))
    print(f"Evidence: {EVIDENCE}")
    return 0


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--world", default="spike13")
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("install-pack")
    snap = sub.add_parser("snapshot")
    snap.add_argument("stage")
    args = parser.parse_args(argv)
    if args.command == "install-pack":
        return cmd_install_pack(args.world)
    return cmd_snapshot(args.stage, args.world)


if __name__ == "__main__":
    sys.exit(main())
