# Server boot and mod loading

Verify that `anatomica` and the API-only consumer mod `anatomica_example` load cleanly together on a real NeoForge 1.21.1 dedicated server, initialize `AnatomicaApi` before consumers inspect it, survive `/reload`, and enforce single-instance isolation.

## Sub-features

- `boot-mods` boots `:neoforge:runSmokeServer` with both `anatomica` and `anatomica_example` active and zero `ModLoadingException`s.
- `boot-api-ready` verifies `AnatomicaApi.isAvailable()` returns `true` when `AnatomicaExampleMod` initializes after `anatomica`.
- `reload-roundtrip` confirms Vanilla `/reload` succeeds cleanly on the running server without errors.
- `isolation-refuse` (negative) confirms `smoke_rcon.py start` refuses a second concurrent server launch while ports/PID are active.

## How to get to it (user POV)

- Install `anatomica` alongside a consumer mod (`anatomica_example`) and start a dedicated NeoForge 1.21.1 server.
- Run `/reload` as a server operator to reload datapacks live.

## Driving it with smoke_rcon.py

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository.
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start` and `smoke_rcon.py --state-dir "$VERIFY_DIR" doctor` exited `0`.

- **Check mod initialization logs.** Read `neoforge/run-smoke/logs/latest.log` and confirm both lines are present and ordered (`Anatomica initialized (API bootstrap active)` before `Anatomica Example Mod setup complete (Anatomica available: true)`). Append the matched lines to `"$VERIFY_DIR/server-boot-and-mod-loading.log"`.
- **Confirm server responsiveness via RCON.** Run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/server-boot-and-mod-loading.log" list`. Expect `There are 0 of a max of 20 players online`.
- **Exercise `/reload`.** Run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/server-boot-and-mod-loading.log" reload`. Expect `Reloading!`, then confirm `neoforge/run-smoke/logs/latest.log` adds no `ModLoadingException`, `ClassNotFoundException`, `FATAL`, or `anatomica` `ERROR` lines.
- **Negative path — refuse double-start.** While the server is still running, attempt a second start: `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" start >> "$VERIFY_DIR/server-boot-and-mod-loading.log" 2>&1`. Expect non-zero exit code and `Refusing to start:` message; confirm the original server still answers `smoke_rcon.py doctor`.
- **Teardown & evidence check.** Run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" stop`. Confirm `$VERIFY_DIR/server-boot-and-mod-loading.log`, `$VERIFY_DIR/transcript.log`, and `$VERIFY_DIR/server-latest.log` still exist and ports `25567`/`25577` are closed.

## Gotchas

- `@Mod` constructors can run concurrently before lifecycle setup events; consumer mods should inspect `AnatomicaApi.isAvailable()` in `FMLCommonSetupEvent` (or gameplay ticks) rather than inside `@Mod` constructors.
- `smoke_rcon.py start` wipes `neoforge/run-smoke/world` and `logs/latest.log` unless `--keep-world` is passed, so readiness checks never match stale logs from a prior run.
- Vanilla `DedicatedServerProperties` logs a benign `[main/ERROR] ... No key layers in MapLike[{}]` when `server.properties` has empty `generator-settings`; filter/check specifically for `ModLoadingException`, `ClassNotFoundException`, `FATAL`, or `anatomica` errors.
