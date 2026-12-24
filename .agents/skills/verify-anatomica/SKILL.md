---
name: verify-anatomica
description: "Scripted verification for Anatomica (NeoForge 1.21.1 anatomy & implant library mod): launches the headless dedicated smoke server with anatomica + anatomica_example, runs RCON doctor checks, verifies API boundary/packaging, and drives mapped features in features/ (M0–M10, incl. inspection sessions, BodyWidget GUI and HUD, vital-part restore, lungless drowning, implant item round-trip, /anatomica reset, inactive reasons, requirements with vanilla predicates, on_incoming_damage, lifecycle hooks, toggle abilities, power upkeep, variants, instant procedures, helpers for consumer mods, removable skin and concealment, hotkeys, HUD elements and zoom, mob bodies with spawn loadouts, loot, looks and hitbox, shared datapack validation rules, simulated players; client-only parts are manual)."
---

# Verify Anatomica

Verify Anatomica end-to-end against a real headless NeoForge 1.21.1 dedicated server (`:neoforge:runSmokeServer`) over RCON, plus the Gradle library/API boundary and JUnit suites (`:core:test`, `:api:javadoc`, `:neoforge:test`, `:example:compileJava`, `:api:jar`, `:neoforge:jar`).

## Surface & Isolation

- **Primary automated surfaces:**
  1. **Headless dedicated NeoForge 1.21.1 server** (`./gradlew :neoforge:runSmokeServer --console=plain`) running `anatomica` + `anatomica_example` in `neoforge/run-smoke/` on TCP port `25567` with RCON on `127.0.0.1:25577`, driven via `.agents/skills/verify-anatomica/scripts/smoke_rcon.py`.
  2. **Library & API consumer surface** (`:core:test`, `:api:javadoc`, `:neoforge:test`, `:example:compileJava`, `:api:jar`, `:neoforge:jar`) proving the `anatomica-api` boundary (`compileOnly project(':api')`), Storage Format v1 / DFU codec parity, Access Transformer visibility, and artifact packaging.
  3. **In-engine NeoForge GameTest surface** (`./gradlew :neoforge:runGameTestServer --console=plain`) executing `anatomica` + `anatomica_example` GameTests with real `ServerPlayer` commands, `EntityEvent.Size`, `Player.setForcedPose`, `BodyAttachments`, API-only consumer queries, (M2a) Procedure API / implant / custom condition-type journeys, (M2b) durational procedures, Totem path, custom step types, and freshness, (M3) effects, disable, resources, maturation, abilities and runtime commands (`m3_*`, `example_m3_*`), (M4) deficit rules and enforcement, grace timers, death routing, `prevent_death`, corpses and `die`/`corpse clear` (`m4_*`, `example_m4_*`), and (M5) visible implants in the appearance and on corpses (`example_m5_*`), and (M6.1) vital-part respawn restore, `permanent_on_vital`, lungless drowning, whole-item implant round-trip and `/anatomica reset` (`m61_*`), (M7) incoming damage with predicate requirements, scaled stacking, the Spike 14 cost log, lifecycle hooks, inactive reasons and toggles (`m7_*`, `spike14_*`, `example_m7_*`), and (M8) power upkeep, variants, item bindings, instant procedures with causes, the `anatomica:procedure` action and drop chances (`m8_*`, `example_m8_*`), and (M9a) skin removal, skinless damage and concealment checked on the packets a second player receives (`m9_*`), and (M9b) hotkeys, HUD data, notifications and view blocks (`m9b_*`), and (M10a) mob loadouts, effects, conversion, loot and commands (`m10_*`, `example_m10_*`). M5 rendering (foreign/replacement limbs, cuboids, mod layers, 3D limb items) is client-only: `bot_view.py` shows a part of it to a real client, the rest stays `blocked` headless.
  4. **Simulated players on a dedicated server** (`.agents/skills/verify-anatomica/scripts/bot_journey.py`) playing one life from join to restart, with the pinned test mod Saddle in a separate game directory on TCP port `25568`.
- **Client-only surfaces (not automatable headless):** 1st/3rd-person limb hiding, chestplate sleeve hiding, 1-eye black screen half, 1-ear mirrored/Mono audio, radial menu, HUD, zoom, and 3D GUI widget require a `./gradlew :neoforge:runClient` playtest (`features/hud-radial-zoom.md` describes how to run one on an invisible display). Uninstallation (Spike 13) needs player data and therefore the three client runs `:spikes:runSpike13Full|NoExample|Vanilla` that share `spikes/run-uninstall/` (see `features/uninstallation.md`). Any journey step that requires a live client reports `blocked` with that unmet precondition.
- **Isolation:** Two smoke instances **cannot** run concurrently because `:neoforge:runSmokeServer` hardcodes `neoforge/run-smoke/` and ports `25567`/`25577`. `smoke_rcon.py start` checks both ports and any tracked `server.pid` and refuses to double-drive a running server.
- **Secrets:** No external secrets or logins are required. `smoke_rcon.py start` generates a per-run random RCON password via `secrets.token_hex(16)` and stores it mode `0600` in `$VERIFY_DIR/rcon.password` (outside the repository).

## Playtest in the real game

The global `playtest` skill reads [playtest.toml](playtest.toml) and [scenarios/](scenarios). It also runs the JUnit tests and the `:neoforge` GameTests. The person types `/playtest` for the whole job.

```bash
PT="python3 -I $HOME/.claude/skills/playtest/scripts/playtest.py"   # from the repository root
$PT plan        # what changed since it last passed, and what nothing covers
$PT run body-model-and-commands
```

Open every picture listed under `LOOK` and record it with `$PT --state-dir DIR judge NAME pass|fail "what you see"`.

Its server has only the `anatomica` jar, without `anatomica_example`; the clients have both. So the scenarios bring their own implants in a datapack (`scenarios/_pack.py`). They cover what players notice: missing parts, implants, the ability menu, HUD, zoom, mobs, corpses, items, client settings (`scenarios/settings_and_looks.py`) and the jar, and what bodies and items remember through a relog or with forged data (`scenarios/saved_state.py`). For everything else, such as the inspection screen, the scripts and recipes below stay the proof. Delete one only when a scenario proves the same.

## Launch

Choose a unique run ID and an evidence directory outside git tracking, then start from an empty world directory (`neoforge/run-smoke/world` is wiped unless `--keep-world` is passed):

```bash
export RUN_ID="run-$(date +%s)"
export VERIFY_DIR="${TMPDIR:-/tmp}/verify-anatomica-$RUN_ID"
python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" start
```

**Ready signal:** `smoke_rcon.py start` waits (up to 300 s) until `neoforge/run-smoke/logs/latest.log` logs `Anatomica initialized (API bootstrap active)`, `Anatomica Example Mod setup complete (Anatomica available: true)`, and `Loaded Anatomica data:`, RCON authenticates on `127.0.0.1:25577`, `list` returns `players online`, and `forceload add -16 -16 31 31` succeeds.

To test persistence across a restart without wiping the world, run `stop` and then `start --keep-world`.

## Doctor

Run this read-only check before driving features or whenever behavior looks off:

```bash
python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" doctor
```

It verifies:
1. The tracked PID in `$VERIFY_DIR/server.pid` is alive.
2. Ports `25567` and `25577` are listening.
3. `neoforge/run-smoke/logs/latest.log` contains `Anatomica initialized (API bootstrap active)`, `Anatomica Example Mod setup complete (Anatomica available: true)`, and `Loaded Anatomica data:` and has no `ModLoadingException` or `FATAL` lines.
4. RCON authenticates with `$VERIFY_DIR/rcon.password` and `list` returns `players online`.

## Drive

Read [features/README.md](features/README.md) and the target feature file(s) under `features/`.

- For live server journeys, execute each command literally via `smoke_rcon.py cmd` (without a leading slash):
  ```bash
  python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" \
    cmd --evidence "$VERIFY_DIR/<feature>.log" '<server command without leading slash>'
  ```
- For library, API-boundary, and packaging journeys, run the exact Gradle and `python3 -m zipfile -l` checks in the feature file and tee outputs into `$VERIFY_DIR/<feature>.log`.

## Evidence

- **Location:** All runtime state and proof artifacts live in `$VERIFY_DIR` (`$TMPDIR/verify-anatomica-$RUN_ID`), never in untracked files inside the repo:
  - `$VERIFY_DIR/transcript.log` — every RCON command and verbatim server response.
  - `$VERIFY_DIR/<feature>.log` — per-feature evidence captured via `--evidence` or tee.
  - `$VERIFY_DIR/server-latest.log` — copy of `neoforge/run-smoke/logs/latest.log` saved on `stop`.
  - `$VERIFY_DIR/gradle.log` — full smoke server stdout/stderr.
- **Proof standards:** Exercise real server commands, real Gradle builds, and real jar inspections—never internal setters or weakened checks. Capture both the mutating/build action and a second read-only inspection (e.g., `latest.log`, `zipfile -l`, or query command). Do not weaken a journey when a precondition is missing; report `fail` or `blocked` with the exact unmet precondition.

## Cleanup

Always run `stop` after a server run (including after a failed run):

```bash
python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" stop
```

`stop` sends RCON `stop`, waits up to 30 s, sends `SIGTERM` (then `SIGKILL` after 10 s) ONLY to the tracked process group in `$VERIFY_DIR/server.pid` (never kills by process name), verifies ports `25567`/`25577` are closed, copies `latest.log` to `$VERIFY_DIR/server-latest.log`, removes `server.pid` and `rcon.password`, and **preserves all evidence files** in `$VERIFY_DIR`.

## Run Modes & Reporting

- **Scoped run** (after a feature or fix): run the relevant Gradle/JUnit check plus `start` → `doctor` → drive the affected `features/<name>.md` recipe(s) → `stop`.
- **Full regression pass** (before milestone or release completion): run all mapped Gradle checks (`:core:test :api:javadoc :neoforge:test :example:compileJava :spikes:compileJava :api:jar :neoforge:jar`, `:neoforge:runGameTestServer` — expect `All 155 required tests passed` — and `:spikes:runGameTestServer` — expect 21) plus `python3 -I scripts/test_smoke_harness.py`, `python3 -I spikes/scripts/test_spike13.py`, `python3 -I scripts/test_bot_journey.py`, `bot_journey.py --state-dir "$VERIFY_DIR"` and then `bot_view.py --state-dir "$VERIFY_DIR"`, and drive every feature file in `features/` against a clean smoke server boot.
- **Summary format:** Report each feature with `pass` / `fail` / `blocked` (naming the exact unmet precondition for `blocked`) plus exact artifact paths under `$VERIFY_DIR`.

## Helpers

- `.agents/skills/verify-anatomica/scripts/smoke_rcon.py` (executable, `python3 -I`):
  - `--state-dir <dir>` (default: `$VERIFY_DIR` or `$TMPDIR/verify-anatomica-default`)
  - `start [--keep-world]` — prepares `neoforge/run-smoke/`, starts `:neoforge:runSmokeServer`, waits for Anatomica + Example Mod initialization + RCON, force-loads `-16 -16 31 31`.
  - `doctor` — read-only health check of PID, ports, mod init log lines, and RCON `list`.
  - `cmd [--evidence <file>] <command...>` — runs an RCON command, prints stdout, appends to `transcript.log` and optional `--evidence` file.
  - `stop` — stops tracked server, copies `server-latest.log`, preserves evidence in `--state-dir`.
- `.agents/skills/verify-anatomica/scripts/client_input.py` (executable, `python3 -I`): `--display :77 --game-dir <dir> --out <dir> <action...>` sends keys and mouse input to a client on an invisible X display; `shot:NAME` saves the game's own screenshot as `<out>/NAME.png`. Setup and examples are in `features/hud-radial-zoom.md`. Never point it at the user's display.
- `.agents/skills/verify-anatomica/scripts/bot_journey.py` (executable, `python3 -I`): `--state-dir <dir>` (required) runs the whole journey of `features/player-life-with-bots.md`, prints `PASS`/`FAIL` per check and exits with `1` if one failed. It starts and stops its own server.
- `.agents/skills/verify-anatomica/scripts/bot_view.py` (executable, `python3 -I`): `--state-dir <dir>` (required) lets a real client on an invisible display look at simulated players and saves PNG files that you must look at. Needs `mutter` and `Xwayland`.
  - Both bot scripts take `--watch` to show the run live in a Minecraft window on the desktop.
