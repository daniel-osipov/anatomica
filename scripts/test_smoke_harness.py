#!/usr/bin/env python3
"""Regression tests for smoke_harness.py and smoke_rcon.py security & lifecycle invariants."""

from pathlib import Path
import stat
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "scripts"))
sys.path.insert(0, str(ROOT / ".agents/skills/verify-anatomica/scripts"))

import smoke_harness  # noqa: E402
import smoke_rcon  # noqa: E402


class SmokeHarnessSecurityAndLifecycleTest(unittest.TestCase):

    def test_write_secret_file_creates_0600_and_rejects_symlink(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            secret_path = base / "rcon.password"
            smoke_harness.write_secret_file(secret_path, "topsecret\n")

            mode = stat.S_IMODE(secret_path.stat().st_mode)
            self.assertEqual(0o600, mode)
            self.assertEqual("topsecret\n", secret_path.read_text(encoding="utf-8"))

            victim = base / "victim.txt"
            victim.write_text("do-not-overwrite", encoding="utf-8")
            symlink_path = base / "symlink.password"
            symlink_path.symlink_to(victim)

            with self.assertRaises(OSError):
                smoke_harness.write_secret_file(symlink_path, "attacker\n")
            self.assertEqual("do-not-overwrite", victim.read_text(encoding="utf-8"))

    def test_ensure_private_dir_sets_0700_and_rejects_symlink(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            private_dir = base / "state"
            smoke_harness.ensure_private_dir(private_dir)

            mode = stat.S_IMODE(private_dir.stat().st_mode)
            self.assertEqual(0o700, mode)

            real_other = base / "real_other"
            real_other.mkdir()
            symlink_dir = base / "state_link"
            symlink_dir.symlink_to(real_other)

            with self.assertRaises(OSError):
                smoke_harness.ensure_private_dir(symlink_dir)

    def test_keep_world_clears_stale_latest_log_before_boot(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            latest_log = Path(tmp) / "latest.log"
            latest_log.write_text(
                f"{smoke_rcon.ANATOMICA_READY}\n{smoke_rcon.EXAMPLE_READY}\n",
                encoding="utf-8",
            )
            smoke_rcon.prepare_boot_log(latest_log)
            self.assertFalse(latest_log.exists(), "Stale latest.log must be cleared even on --keep-world")

    def test_fatal_boot_log_detected(self) -> None:
        clean_log = "[main/INFO]: Starting Minecraft server\n"
        self.assertIsNone(smoke_rcon.logs_show_fatal(clean_log))

        crash_log = "[main/FATAL] [net.neoforged.fml.ModLoader/CORE]: ModLoadingException: broken\n"
        self.assertIsNotNone(smoke_rcon.logs_show_fatal(crash_log))


if __name__ == "__main__":
    unittest.main()
