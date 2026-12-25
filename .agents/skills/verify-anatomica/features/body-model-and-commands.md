# Body model, datapack schema, and commands

Verify that Anatomica loads the data-driven natural body schema (16 parts + 2 regions, 12 default functions), `model/hitbox.json`, and `model/hopping.json` on the dedicated NeoForge 1.21.1 server, survives `/reload`, exposes `/anatomica inspect` and `/anatomica set`, enforces non-removability, and passes command + consumer API GameTests.

## Sub-features

- `datapack-schema-load` loads `anatomica/function/*.json` (12 functions), `anatomica/body/default.json` (18 entries), `model/hitbox.json`, and `model/hopping.json` via `SimplePreparableReloadListener` and logs summary counts on boot and `/reload`.
- `api-body-view` exposes read-only `BodyView`, `PartView`, `PartOrigin`, and `isUnmodified()` via `AnatomicaApi.body(player)` to `anatomica_example` (`ExampleApiGameTests`) while returning `Optional.empty()` for non-player mobs.
- `commands-inspect-set` drives `/anatomica inspect [target]` and `/anatomica set <part> natural|missing [target]` (supporting both `anatomica:<part>` and shorthand `<part>`), updating `BodyView`, active functions, hitbox dimensions, and transient locomotion modifiers. Since M6, `set` runs as an instant procedure (`internal/procedure/InstantPartState`, creative source, removed items discarded): body lock, cascade and procedure events apply. `missing` cascades dependent implants (a blade on a cyber arm goes with it); `natural` installs or swaps in the patient's own part (a replacement is `replace`d, a non-replaceable foreign part is removed then reinstalled); setting the current state again is a no-op success.
- `non-removable-reject` (negative) rejects `/anatomica set anatomica:brain missing` cleanly without mutating body state, RCON rejects missing player targets cleanly (`Invalid name or UUID`), and a `set` whose procedure cannot start (body locked by a running procedure, `Start` cancelled) or fails validation returns `0` with the rejection or the `ProcedureCommands.report` messages instead of changing the body.

## How to get to it (user POV)

- Install `anatomica` (and optionally a consumer mod like `anatomica_example` or custom datapacks with `body_patches/`) and start a server or singleplayer world.
- Operators (permission level 2) run `/anatomica inspect [player]` and `/anatomica set <part> natural|missing [player]` for playtesting.

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository (`mkdir -p "$VERIFY_DIR"`).
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start` and `smoke_rcon.py --state-dir "$VERIFY_DIR" doctor` exited `0`.

- **Verify datapack schema load on boot.** Run `grep -E "Loaded Anatomica data:|ModLoadingException|ClassNotFoundException|FATAL" neoforge/run-smoke/logs/latest.log | tee -a "$VERIFY_DIR/body-model-and-commands.log"` and verify `Loaded Anatomica data: 12 functions, 18 parts, 2 body patches, 3 slot categories, 17 implants, 1 implant patches, 2 resources` appears (the patch, categories, and implants come from `anatomica_example`) with zero exceptions or `anatomica` `ERROR` lines (`grep -E "ERROR.*anatomica" neoforge/run-smoke/logs/latest.log` returns no matches).
- **Exercise `/reload` live.** Run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/body-model-and-commands.log" reload`. Confirm `Reloading!`, wait 2 s, and re-run `grep "Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tee -a "$VERIFY_DIR/body-model-and-commands.log"` to confirm two identical `Loaded Anatomica data: 12 functions, 18 parts, 2 body patches, ...` entries.
- **Negative path — a broken `model/hitbox.json` keeps the last good config.** All `model/*.json` files (`hitbox`, `hopping`, `decay`, `procedure`, `runtime`, `abilities`, `power`, `death`, ...) are declared once in core `ModelSections`, load with per-file fallback, and reach clients as their effective JSON. Run:
  ```bash
  D=neoforge/run-smoke/world/datapacks/verify_hitbox
  mkdir -p "$D/data/anatomica/model"
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' '{"legless":{"model_y_offset":-0.5,"mob_height_factor":0.625,"poses":{}}}' > "$D/data/anatomica/model/hitbox.json"
  python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/body-model-and-commands.log" reload
  sleep 4
  grep "model/hitbox.json\|Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tail -2 | tee -a "$VERIFY_DIR/body-model-and-commands.log"
  rm -rf "$D" && python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/body-model-and-commands.log" reload
  ```
  Expect `Failed loading anatomica:model/hitbox.json; keeping fallback: Invalid data in 'anatomica:model/hitbox.json' at field 'legless.poses.standing': Missing required 'standing' pose`, followed by a normal `Loaded Anatomica data: 12 functions, 18 parts, ...` line: the rest of the reload still applies. There is no `data dump` for hitbox or hopping; the GameTests (`m1_leglesshitboxforcedposeandscale`, `m2_datapacksyncpayloadfitswith200implants`) cover the applied values and the JSON sync round trip.
- **Verify `/anatomica` command tree registration.** Run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/body-model-and-commands.log" help anatomica`. Expect `/anatomica inspect [<target>]` and `/anatomica set <part> <state> [<target>]`. Since M2b, `inspect` also prints a `Running Procedures: <none>` line.
- **Negative path — reject missing player target via RCON.** Run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/body-model-and-commands.log" "anatomica set anatomica:brain missing NonExistentPlayer"`. Expect `Invalid name or UUID`.
- **Teardown & run in-engine command/API GameTests.** Stop the smoke server (`smoke_rcon.py --state-dir "$VERIFY_DIR" stop`), then run `./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/body-model-and-commands.log"`. Expect `All 163 required tests passed :)`, including `m1_naturalbodyandapiview`, `m1_setandinspectcommands` (verifying `/anatomica set`, shorthand `left_leg`, `/anatomica inspect`, and negative rejection of `anatomica:brain` → `missing`), `m6_setcommandrunsasinstantprocedure` (`set` cascades a blade off a removed cyber arm and restores the patient's own arm), and `example_apiqueriesworkwithoutinternals`.

## Gotchas

- `EntityArgument.player()` in `/anatomica set` and `/anatomica inspect` requires an online player; offline RCON sessions cannot pass a real player entity unless a client is connected, which is why `m1_setandinspectcommands` tests full command execution with an embedded `ServerPlayer` in `:neoforge:runGameTestServer`.
- `set` is no longer a raw state write: it goes through `ProcedureService.validate`/`start`, so a running durational procedure on the same patient locks it out, and consumer `ProcedureEvent` listeners see it. GameTests that only need a state change use `AnatomicaGameTests.setPart(entity, id, state)`, which calls the same `InstantPartState.set` for players. Only `m6_setcommandrunsasinstantprocedure` covers cascade and own-part restore; the smoke server has no player to target.
- Vanilla `DedicatedServerProperties` logs a benign `[main/ERROR] ... No key layers in MapLike[{}]` on empty `server.properties`; check specifically for `ModLoadingException`, `ClassNotFoundException`, `FATAL`, or `anatomica` errors.
