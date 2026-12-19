#!/usr/bin/env python3
"""Headless dedicated server lifecycle & RCON helper for verify-anatomica.

Keeps all runtime state and proof artifacts in --state-dir (default: $VERIFY_DIR or
$TMPDIR/verify-anatomica-default), outside git tracking.
"""
import argparse
import os
import secrets
import shutil
import sys
import tempfile
import time
from pathlib import Path

START_TIMEOUT_S = 300
STOP_TIMEOUT_S = 30

ANATOMICA_READY = "Anatomica initialized (API bootstrap active)"
EXAMPLE_READY = "Anatomica Example Mod setup complete (Anatomica available: true)"
DATA_READY = "Loaded Anatomica data:"


def find_repo_root() -> Path:
    here = Path(__file__).resolve()
    for parent in here.parents:
        if (parent / "gradlew").is_file():
            return parent
    raise RuntimeError(f"Could not locate repo root (gradlew) above {here}")


ROOT = find_repo_root()
_SCRIPTS_DIR = str(ROOT / "scripts")
if _SCRIPTS_DIR not in sys.path:
    sys.path.insert(0, _SCRIPTS_DIR)

from smoke_harness import (  # noqa: E402
    RCON_PORT,
    RUN as RUN_DIR,
    SERVER_PORT,
    Rcon,
    ensure_ports_free,
    ensure_private_dir,
    port_listening,
    prepare_run_dir,
    start_server,
    target_alive,
    terminate_process_group,
    write_secret_file,
)

LATEST_LOG = RUN_DIR / "logs" / "latest.log"


def default_state_dir() -> Path:
    env = os.environ.get("VERIFY_DIR")
    if env:
        return Path(env)
    return Path(tempfile.gettempdir()) / "verify-anatomica-default"


def read_pid(state_dir: Path) -> int | None:
    pid_file = state_dir / "server.pid"
    if not pid_file.is_file():
        return None
    try:
        return int(pid_file.read_text(encoding="utf-8").strip())
    except ValueError:
        return None


def read_password(state_dir: Path) -> str:
    pw_file = state_dir / "rcon.password"
    if not pw_file.is_file():
        raise RuntimeError(f"Missing RCON password file: {pw_file}")
    return pw_file.read_text(encoding="utf-8").strip()


def logs_show_ready(log_text: str) -> bool:
    return ANATOMICA_READY in log_text and EXAMPLE_READY in log_text and DATA_READY in log_text


def logs_show_fatal(log_text: str) -> str | None:
    for line in log_text.splitlines():
        if "ModLoadingException" in line or "/FATAL]" in line:
            return line
    return None


def prepare_boot_log(log_path: Path) -> None:
    """Remove any prior latest.log before launch so readiness checks never match stale boots."""
    if log_path.is_file() or log_path.is_symlink():
        log_path.unlink()


def cmd_start(state_dir: Path, keep_world: bool) -> int:
    existing_pid = read_pid(state_dir)
    if existing_pid is not None and target_alive(existing_pid):
        print(f"Refusing to start: tracked process {existing_pid} is already alive in {state_dir}", file=sys.stderr)
        return 1
    try:
        ensure_ports_free()
    except RuntimeError as exc:
        print(exc, file=sys.stderr)
        return 1

    ensure_private_dir(state_dir)
    prepare_boot_log(LATEST_LOG)

    password = secrets.token_hex(16)
    pw_file = state_dir / "rcon.password"
    write_secret_file(pw_file, password + "\n")

    prepare_run_dir(password, clean_world=not keep_world)
    gradle_log = state_dir / "gradle.log"
    process = start_server(gradle_log, append=keep_world)
    (state_dir / "server.pid").write_text(f"{process.pid}\n", encoding="utf-8")

    deadline = time.time() + START_TIMEOUT_S
    try:
        while time.time() < deadline:
            if process.poll() is not None:
                raise RuntimeError(f"Server exited early with code {process.returncode}; see {gradle_log}")
            log_text = LATEST_LOG.read_text("utf-8", "replace") if LATEST_LOG.is_file() else ""
            fatal_line = logs_show_fatal(log_text)
            if fatal_line is not None:
                raise RuntimeError(f"Server hit fatal loading error ({fatal_line}); see {LATEST_LOG}")
            if logs_show_ready(log_text) and port_listening(RCON_PORT):
                try:
                    with Rcon(password) as rcon:
                        if "players online" in rcon.command("list"):
                            rcon.command("forceload add -16 -16 31 31")
                            print(
                                f"Smoke server ready (pid={process.pid}, state_dir={state_dir}, "
                                f"ports={SERVER_PORT}/{RCON_PORT})"
                            )
                            return 0
                except (OSError, RuntimeError):
                    pass
            time.sleep(2.0)
        raise RuntimeError(f"Server did not become ready within {START_TIMEOUT_S}s; see {gradle_log}")
    except Exception as exc:
        print(f"Start failed: {exc}", file=sys.stderr)
        cmd_stop(state_dir)
        return 1


def cmd_doctor(state_dir: Path) -> int:
    pid = read_pid(state_dir)
    if pid is None or not target_alive(pid):
        print(f"DOCTOR FAIL: no live tracked process in {state_dir / 'server.pid'}", file=sys.stderr)
        return 1
    if not port_listening(RCON_PORT) or not port_listening(SERVER_PORT):
        print(f"DOCTOR FAIL: expected ports {SERVER_PORT}/{RCON_PORT} are not listening", file=sys.stderr)
        return 1
    if not LATEST_LOG.is_file():
        print(f"DOCTOR FAIL: missing server log {LATEST_LOG}", file=sys.stderr)
        return 1
    log_text = LATEST_LOG.read_text("utf-8", "replace")
    if ANATOMICA_READY not in log_text:
        print(f"DOCTOR FAIL: missing '{ANATOMICA_READY}' in {LATEST_LOG}", file=sys.stderr)
        return 1
    if EXAMPLE_READY not in log_text:
        print(f"DOCTOR FAIL: missing '{EXAMPLE_READY}' in {LATEST_LOG}", file=sys.stderr)
        return 1
    if DATA_READY not in log_text:
        print(f"DOCTOR FAIL: missing '{DATA_READY}' in {LATEST_LOG}", file=sys.stderr)
        return 1
    fatal_line = logs_show_fatal(log_text)
    if fatal_line is not None:
        print(f"DOCTOR FAIL: fatal mod loading errors detected: {fatal_line}", file=sys.stderr)
        return 1
    try:
        with Rcon(read_password(state_dir)) as rcon:
            listing = rcon.command("list")
    except Exception as exc:
        print(f"DOCTOR FAIL: RCON check failed: {exc}", file=sys.stderr)
        return 1
    if "players online" not in listing:
        print(f"DOCTOR FAIL: unexpected RCON list reply: {listing!r}", file=sys.stderr)
        return 1

    print(
        f"DOCTOR PASS: pid={pid}, ports={SERVER_PORT}/{RCON_PORT}, "
        f"anatomica=ok, example=ok, data=ok, rcon='{listing.strip()}'"
    )
    return 0


def cmd_exec(state_dir: Path, command: str, evidence: Path | None) -> int:
    with Rcon(read_password(state_dir)) as rcon:
        response = rcon.command(command)

    state_dir.mkdir(parents=True, exist_ok=True)
    entry = f">>> {command}\n{response.rstrip()}\n\n"
    with open(state_dir / "transcript.log", "a", encoding="utf-8") as fh:
        fh.write(entry)
    if evidence is not None:
        evidence.parent.mkdir(parents=True, exist_ok=True)
        with open(evidence, "a", encoding="utf-8") as fh:
            fh.write(entry)

    sys.stdout.write(response)
    if response and not response.endswith("\n"):
        sys.stdout.write("\n")
    return 0


def cmd_stop(state_dir: Path) -> int:
    pid = read_pid(state_dir)
    pw_file = state_dir / "rcon.password"
    if pw_file.is_file() and port_listening(RCON_PORT):
        try:
            with Rcon(read_password(state_dir)) as rcon:
                rcon.send_only("stop")
        except (OSError, RuntimeError):
            pass

    deadline = time.time() + STOP_TIMEOUT_S
    while time.time() < deadline:
        ports_down = not port_listening(RCON_PORT) and not port_listening(SERVER_PORT)
        proc_down = pid is None or not target_alive(pid)
        if ports_down and proc_down:
            break
        time.sleep(0.5)

    if pid is not None and (target_alive(pid, group=True) or port_listening(RCON_PORT) or port_listening(SERVER_PORT)):
        terminate_process_group(pid)

    if LATEST_LOG.is_file():
        state_dir.mkdir(parents=True, exist_ok=True)
        shutil.copy2(LATEST_LOG, state_dir / "server-latest.log")

    for transient in (state_dir / "server.pid", pw_file):
        if transient.exists():
            transient.unlink()

    if port_listening(RCON_PORT) or port_listening(SERVER_PORT):
        print("STOP WARN: server ports still listening after cleanup", file=sys.stderr)
        return 1

    print(f"Smoke server stopped cleanly; evidence preserved in {state_dir}")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Drive Anatomica headless smoke server via RCON.")
    parser.add_argument("--state-dir", type=Path, default=default_state_dir(), help="External state/evidence directory")
    sub = parser.add_subparsers(dest="action", required=True)

    start_p = sub.add_parser("start", help="Start :neoforge:runSmokeServer and wait until ready")
    start_p.add_argument("--keep-world", action="store_true", help="Keep existing neoforge/run-smoke/world")

    sub.add_parser("doctor", help="Read-only readiness check")

    cmd_p = sub.add_parser("cmd", help="Run an RCON command and log evidence")
    cmd_p.add_argument("--evidence", type=Path, default=None, help="Additional evidence log file to append")
    cmd_p.add_argument("command", nargs="+", help="Server command string (without leading slash)")

    sub.add_parser("stop", help="Stop the tracked server and preserve evidence")

    args = parser.parse_args()
    if args.action == "start":
        return cmd_start(args.state_dir, args.keep_world)
    if args.action == "doctor":
        return cmd_doctor(args.state_dir)
    if args.action == "cmd":
        return cmd_exec(args.state_dir, " ".join(args.command), args.evidence)
    if args.action == "stop":
        return cmd_stop(args.state_dir)
    return 2


if __name__ == "__main__":
    sys.exit(main())
