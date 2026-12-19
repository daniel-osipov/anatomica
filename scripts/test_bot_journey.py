#!/usr/bin/env python3
"""Tests for the pure helpers of bot_journey.py; the journey itself needs a server."""

import hashlib
from pathlib import Path
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / ".agents/skills/verify-anatomica/scripts"))

import bot_journey  # noqa: E402
import bot_view  # noqa: E402

INSPECT = [
    "=== Anatomica Body: Bot1 ===",
    "Unmodified: false",
    "Parts (2): anatomica:left_eye=missing, anatomica:right_arm=replaced(repl=anatomica_example:cyber_arm)",
    "Active Deficits: anatomica:both_legs_missing(replaces anatomica:one_leg_missing)",
    "Installed Implants (1): anatomica_example:cyber_arm@anatomica:right_arm"
    "[e2b2380f-0fe7-493d-acbd-5edf2e92af67]{on_death keep/corpse}",
]


class BotJourneyTest(unittest.TestCase):

    def test_body_reads_parts_and_implants(self) -> None:
        body = bot_journey.Body.parse(INSPECT)
        self.assertFalse(body.unmodified)
        self.assertEqual("missing", body.parts["anatomica:left_eye"])
        self.assertEqual("replaced(repl=anatomica_example:cyber_arm)", body.parts["anatomica:right_arm"])
        self.assertEqual(["e2b2380f-0fe7-493d-acbd-5edf2e92af67"], body.implants)

    def test_body_refuses_output_without_parts(self) -> None:
        with self.assertRaises(bot_journey.JourneyError):
            bot_journey.Body.parse(["No player was found"])

    def test_verified_jar_rejects_and_removes_a_wrong_checksum(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            jar = Path(tmp) / "saddle.jar"
            jar.write_bytes(b"tampered")
            with self.assertRaises(bot_journey.JourneyError):
                bot_journey.verify_jar(jar, hashlib.sha256(b"original").hexdigest())
            self.assertFalse(jar.exists())
            jar.write_bytes(b"original")
            bot_journey.verify_jar(jar, hashlib.sha256(b"original").hexdigest())
            self.assertTrue(jar.exists())

    def test_log_problems_ignore_only_the_known_vanilla_line(self) -> None:
        log = "\n".join([
            "[18:28:11] [main/ERROR] [minecraft/DedicatedServerProperties]: No key layers in MapLike[{}]",
            "[18:28:12] [Server thread/INFO] [minecraft/MinecraftServer]: Done",
            "[18:28:13] [Server thread/ERROR] [io.gi.da.an/]: broken",
            "java.lang.IllegalStateException: boom",
        ])
        self.assertEqual(2, len(bot_journey.log_problems(log)))

    def test_exit_reason_names_each_compile_error_once(self) -> None:
        error = "/repo/core/src/main/java/a/Foo.java:12: error: cannot find symbol"
        with tempfile.TemporaryDirectory() as tmp:
            log = Path(tmp) / "server.log"
            log.write_text(f"{error}\n    symbol: x\n  {error}\n  /repo/b/Bar.java:3: error: ';' expected\n", "utf-8")
            reason = bot_journey.exit_reason(log)
            self.assertIn("does not compile (2 errors)", reason)
            self.assertEqual(1, reason.count("Foo.java:12: cannot find symbol"))
            self.assertIn("Bar.java:3: ';' expected", reason)
            self.assertIn(str(log), reason)

    def test_exit_reason_without_compile_errors_points_to_the_log(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            log = Path(tmp) / "server.log"
            log.write_text("BUILD FAILED\n", "utf-8")
            reason = bot_journey.exit_reason(log)
            self.assertNotIn("compile", reason)
            self.assertIn(str(log), reason)

    def test_foreign_arm_goes_into_the_parts_of_the_body(self) -> None:
        parts = b"\x0a\x00\x05parts"
        saved = b"\x0a\x00\x00\x0a\x00\x0eanatomica:body" + parts + b"\x00\x00\x00"
        changed = bot_view.with_foreign_arm(saved, "Wide")
        head, tail = saved.split(parts)
        self.assertTrue(changed.startswith(head + parts + b"\x0a\x00\x12anatomica:left_arm\x08\x00\x05state"))
        self.assertTrue(changed.endswith(b"\x08\x00\x04name\x00\x04Wide\x00\x00" + tail))
        self.assertIn(str(bot_view.offline_uuid("Wide")).encode(), changed)

    def test_foreign_arm_needs_a_saved_body_without_a_changed_arm(self) -> None:
        with self.assertRaises(bot_journey.JourneyError):
            bot_view.with_foreign_arm(b"\x0a\x00\x00\x00", "Wide")


if __name__ == "__main__":
    unittest.main()
