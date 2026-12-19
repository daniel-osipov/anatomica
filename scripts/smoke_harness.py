"""Shared headless smoke-server and RCON client harness for Anatomica."""
from collections.abc import Sequence
import os
import shutil
import signal
import socket
import struct
import subprocess
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RUN = ROOT / "neoforge" / "run-smoke"
WORLD = RUN / "world"
RCON_PORT = 25577
SERVER_PORT = 25567


class Rcon:
    LOGIN, COMMAND = 3, 2
    CHUNK = 4096

    def __init__(self, password: str, port: int = RCON_PORT):
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=10.0)
        self.next_id = 1
        try:
            self._write(self.LOGIN, password)
            if self._read()[0] == -1:
                raise RuntimeError("RCON login failed")
        except BaseException:
            self.sock.close()
            raise

    def __enter__(self) -> "Rcon":
        return self

    def __exit__(self, *_exc) -> None:
        self.close()

    def close(self) -> None:
        self.sock.close()

    def _write(self, kind: int, body: str) -> int:
        request_id = self.next_id
        self.next_id += 1
        payload = body.encode("utf-8") + b"\x00\x00"
        self.sock.sendall(struct.pack("<iii", len(payload) + 8, request_id, kind) + payload)
        return request_id

    def _read(self) -> tuple[int, str]:
        length = struct.unpack("<i", self._exactly(4))[0]
        data = self._exactly(length)
        request_id, _ = struct.unpack("<ii", data[:8])
        return request_id, data[8:-2].decode("utf-8", "replace")

    def _exactly(self, n: int) -> bytes:
        buf = b""
        while len(buf) < n:
            chunk = self.sock.recv(n - len(buf))
            if not chunk:
                raise RuntimeError("RCON connection closed")
            buf += chunk
        return buf

    def send_only(self, cmd: str) -> int:
        """Send a command without waiting for a response (used for stop)."""
        return self._write(self.COMMAND, cmd)

    def command(self, cmd: str) -> str:
        """Execute one command synchronously, assembling multi-packet responses."""
        request_id = self.send_only(cmd)
        out = []
        while True:
            try:
                reply_id, text = self._read()
            except socket.timeout:
                if not out:
                    raise
                break
            if reply_id != request_id:
                raise RuntimeError(f"RCON framing mismatch: expected id {request_id}, got {reply_id}")
            out.append(text)
            if len(text.encode("utf-8")) < self.CHUNK:
                break
        return "".join(out)


def port_listening(port: int) -> bool:
    try:
        with socket.create_connection(("127.0.0.1", port), timeout=1.0):
            return True
    except OSError:
        return False


def ensure_ports_free() -> None:
    for port in (SERVER_PORT, RCON_PORT):
        if port_listening(port):
            raise RuntimeError(f"Refusing to start: TCP port {port} is already in use")


def target_alive(target: int, *, group: bool = False) -> bool:
    """Return True if a PID or process group ID still exists."""
    probe = os.killpg if group else os.kill
    try:
        probe(target, 0)
        return True
    except ProcessLookupError:
        return False
    except PermissionError:
        return True


def terminate_process_group(pgid: int, timeout_s: float = 10.0) -> None:
    """Terminate a tracked process group via SIGTERM, escalating to SIGKILL if needed."""
    if not target_alive(pgid, group=True):
        return
    try:
        os.killpg(pgid, signal.SIGTERM)
    except ProcessLookupError:
        return
    deadline = time.time() + timeout_s
    while time.time() < deadline:
        if not target_alive(pgid, group=True) and not port_listening(RCON_PORT) and not port_listening(SERVER_PORT):
            return
        time.sleep(0.5)
    if target_alive(pgid, group=True):
        try:
            os.killpg(pgid, signal.SIGKILL)
        except ProcessLookupError:
            pass


def ensure_private_dir(path: Path) -> None:
    """Create a private 0700 directory, rejecting symlinked paths."""
    if path.is_symlink():
        raise OSError(f"Refusing to use symlinked state directory: {path}")
    path.mkdir(parents=True, mode=0o700, exist_ok=True)
    if path.is_symlink() or not path.is_dir():
        raise OSError(f"State path is not a real directory: {path}")
    os.chmod(path, 0o700)


def write_secret_file(path: Path, text: str) -> None:
    """Atomically create/overwrite a 0600 file without following symlinks."""
    flags = os.O_WRONLY | os.O_CREAT | os.O_TRUNC
    if hasattr(os, "O_NOFOLLOW"):
        flags |= os.O_NOFOLLOW
    fd = os.open(path, flags, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as f:
        os.fchmod(f.fileno(), 0o600)
        f.write(text)


def prepare_run_dir(password: str, clean_world: bool = True) -> None:
    RUN.mkdir(parents=True, exist_ok=True)
    if clean_world:
        shutil.rmtree(WORLD, ignore_errors=True)
    (RUN / "eula.txt").write_text("eula=true\n", encoding="utf-8")
    props_path = RUN / "server.properties"
    props_text = "\n".join([
        "server-ip=127.0.0.1",
        "enable-rcon=true",
        f"rcon.port={RCON_PORT}",
        f"rcon.password={password}",
        f"server-port={SERVER_PORT}",
        "online-mode=false",
        "level-name=world",
        "level-type=minecraft\\:flat",
        "generate-structures=false",
        "",
    ])
    write_secret_file(props_path, props_text)


def start_server(log_path: Path, append: bool = False, extra_args: Sequence[str] = ()) -> subprocess.Popen:
    mode = "a" if append else "w"
    with open(log_path, mode, encoding="utf-8") as log_file:
        return subprocess.Popen(
            ["./gradlew", ":neoforge:runSmokeServer", "--console=plain", *extra_args],
            cwd=ROOT,
            stdout=log_file,
            stderr=subprocess.STDOUT,
            stdin=subprocess.DEVNULL,
            start_new_session=True,
        )
