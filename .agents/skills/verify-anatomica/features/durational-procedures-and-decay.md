# Durational procedures and decay

Verify that procedures can run over time and abort automatically on patient death, patient or surgeon logout, and server stop. A lethal complication goes through vanilla's Totem path, and `ProcedureEvent.Totem` decides the mode. Custom `anatomica:procedure_step_type`s expand into built-in steps. Removed biological items carry the lazy `anatomica:freshness` component: they convert to `decay_result` when the inventory sweep or an opened container resolves them, they pause under cooling, and the server rejects them as `part_spoiled` once spoiled. The tuning comes from `model/decay.json` and `model/procedure.json`.

## Sub-features

- `durational-api`: `RunningProcedure.id()/progress()/complete()/abort()`. The body stays locked until the procedure ends. A cancelled `ProcedureEvent.Progress` aborts with `CANCELLED`.
- `auto-abort`: `PATIENT_DIED`, `PATIENT_LOGGED_OUT`, `SURGEON_LOGGED_OUT`, and `SERVER_STOPPING`. Each procedure aborts exactly once and unlocks.
  - If one abort fails (a source whose `unlock()` throws), the others still abort; the `Abort` event still fires, and the first error is rethrown afterwards.
  - An `Abort` listener that aborts another running procedure does not break the loop.
  - A `complete()` whose re-validation throws (a third-party step type or `Validate`/`Totem` listener) ends the procedure and unlocks the body before rethrowing.
  - A `ProcedureItemSink` that throws gets every other removed item too. `ProcedureEvent.Complete` and the lifecycle hooks still run, then the first exception reaches the caller (`example_failingsinkstillgetstheotheritems`, `example_failingsinkdoesnotleavebodylocked`).
  - A removed patient entity (for example the old `ServerPlayer` after leaving the End) fails validation with `patient_unavailable`, so `complete()` aborts with `REVALIDATION_FAILED` and nothing is taken or committed.
- `lethal-complication`:
  - `ProcedureEvent.Risk` can prevent it (`PREVENTED`).
  - Invulnerable patients are spared (`SPARED`).
  - Without a Totem the patient dies (`DIED`, with the death message `<name> died on the operating table`).
  - With a Totem, the result depends on the Totem mode: `TOTEM_SUCCESS` (the procedure completes), `TOTEM_SURVIVED` (it aborts), `TOTEM_CUSTOM` (it keeps running), or `NO_EFFECT` (the patient dies).
  - `ValidationResult.totem()` reports whether a Totem is held and which mode applies.
- `custom-step-types`: `ProcedureStep.custom(type, params, inputs)` expands through the registry. Errors such as `unknown_step_type`, `nested_custom_step`, `undeclared_input`, and the step type's own rejection codes are reported at the custom step's index.
- `freshness`: `FreshnessApi` (`attach`, `setDecayRate`, `remaining`, `isSpoiled`, `resolve`) works on any item.
  - Removed natural parts get freshness automatically, and so do implants tagged `anatomica:biological`.
  - Spoiled stacks are converted in place when a container opens and by the throttled inventory sweep.
  - With `stay_spoiled`, the item keeps its identity.
  - Spoiled inputs are rejected with `part_spoiled`.
  - A `decay_result` that is `minecraft:air` or not an item keeps the spoiled stack and logs a warning. A converted stack is capped at the result's max stack size (3 spoiled beef with `minecraft:potion` become 1 potion).
- `model-config`: `model/decay.json` and `model/procedure.json` load with last-known-good fallback, reported by file and field. `/anatomica data dump decay|procedure` shows the live values, and `inspect` shows `Running Procedures`.
- `freshness-display` (client only): a freshness bar on every item that carries the component (cyan while cooled), plus a tooltip `Fresh: N s` / `(cooled xR)` / `Spoiled`.

## How to get to it (user POV)

- Mod authors call `AnatomicaApi.procedures().start(...)`, then `progress(f)`, `lethalComplication()`, and `complete()`. They listen to `ProcedureEvent.Progress`, `Risk`, `Totem`, and `Abort`, and register step types with `DeferredRegister.create(AnatomicaRegistries.PROCEDURE_STEP_TYPE, modId)` (see `anatomica_example:swap_heart`). Cooling containers call `FreshnessApi.setDecayRate(stack, rate, now)` on insert and extract (see `anatomica_example` `CryoBox`).
- Modpack authors override `data/anatomica/model/decay.json` (`default_ticks`, `kind_ticks`, `part_ticks`, `biological_implant_ticks`, `decay_result`, `sweep_interval_ticks`, `cooling_presets`) and `data/anatomica/model/procedure.json` (`default_totem_mode`: `guaranteed_success|survive_only|no_effect|custom_handling`, and `vital_grace_ticks`, which is reserved for M4).
- Operators run `/anatomica data dump decay|procedure` and `/anatomica inspect`. There is no command for complications or Totems, because those exist only through the API.

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository.
- The smoke server was started with `smoke_rcon.py --state-dir "$VERIFY_DIR" start`, and `smoke_rcon.py --state-dir "$VERIFY_DIR" doctor` exited `0`.

- **Dump the live model config.** Run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/durational-procedures-and-decay.log" "anatomica data dump decay"`. Expect:
  ```
  Decay: DecayConfig[defaultTicks=24000, kindTicks={LIMB=24000, ORGAN=12000}, partTicks={anatomica:skin=12000}, biologicalImplantTicks=12000, decayResult=minecraft:rotten_flesh, sweepIntervalTicks=20, coolingPresets={cold=0.1, cryo=0.0}]
  ```
  The entries inside `kindTicks={…}` and `coolingPresets={…}` can appear in any order, because the maps are immutable copies whose order changes between JVM runs. Compare their contents, not the exact string.
  Then run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/durational-procedures-and-decay.log" "anatomica data dump procedure"` and expect `Procedure: ProcedureConfig[defaultTotemMode=GUARANTEED_SUCCESS, vitalGraceTicks=200]`.
- **Command tree.** Run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/durational-procedures-and-decay.log" "help anatomica"` and expect `/anatomica data dump (implant|slot_category|body|decay|procedure|...)`.
- **Negative path: broken model files keep the last good values; valid overrides apply; removal restores the defaults.** Run:
  ```bash
  S=.agents/skills/verify-anatomica/scripts/smoke_rcon.py; E="$VERIFY_DIR/durational-procedures-and-decay.log"
  D=neoforge/run-smoke/world/datapacks/verify_decay
  mkdir -p "$D/data/anatomica/model"
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' '{"default_ticks":-5,"biological_implant_ticks":100,"decay_result":"minecraft:rotten_flesh","sweep_interval_ticks":20}' > "$D/data/anatomica/model/decay.json"
  printf '%s' '{"default_totem_mode":"maybe","vital_grace_ticks":200}' > "$D/data/anatomica/model/procedure.json"
  python3 -I $S --state-dir "$VERIFY_DIR" cmd --evidence "$E" reload; sleep 4
  grep "model/decay.json\|model/procedure.json" neoforge/run-smoke/logs/latest.log | tail -2 | tee -a "$E"
  python3 -I $S --state-dir "$VERIFY_DIR" cmd --evidence "$E" "anatomica data dump decay"
  printf '%s' '{"default_ticks":6000,"biological_implant_ticks":100,"decay_result":"minecraft:bone","sweep_interval_ticks":40}' > "$D/data/anatomica/model/decay.json"
  rm "$D/data/anatomica/model/procedure.json"
  python3 -I $S --state-dir "$VERIFY_DIR" cmd --evidence "$E" reload; sleep 4
  python3 -I $S --state-dir "$VERIFY_DIR" cmd --evidence "$E" "anatomica data dump decay"
  rm -rf "$D"; python3 -I $S --state-dir "$VERIFY_DIR" cmd --evidence "$E" reload; sleep 4
  python3 -I $S --state-dir "$VERIFY_DIR" cmd --evidence "$E" "anatomica data dump decay"
  ```
  Expect the following:
  - The broken files log `Failed loading anatomica:model/decay.json; keeping fallback: Invalid data in 'anatomica:model/decay.json' at field 'default_ticks': Expected positive integer, was -5`, plus the matching `procedure.json` error at field `default_totem_mode` (`Unknown totem mode 'maybe'`).
  - The first dump still shows `defaultTicks=24000`.
  - The valid override shows `defaultTicks=6000, kindTicks={}, partTicks={}, ..., decayResult=minecraft:bone, sweepIntervalTicks=40, coolingPresets={}`. The override replaces the whole file; it is not merged.
  - After the datapack is removed, the defaults are back.
- **In-engine GameTests.** Stop the server, then run `./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/durational-procedures-and-decay.log"`. Expect `All 160 required tests passed :)` and the log lines `ExTotem0 has reached the goal [Postmortal]`, `ExTotem2 died on the operating table`, and `ExNoTotem died on the operating table`. The M2b tests are:
  - `example_durationalprocedureprogresslockandfreshpart`
  - `example_lethalcomplicationwithouttotemabortsonce` (`DIED` with exactly one `PATIENT_DIED` abort, then `PREVENTED`, then a creative patient `SPARED`)
  - `example_totemmodesdecidetheprocedure` (all four modes, `totem()` reported, Totem consumed)
  - `example_spoiledpartisrejected`
  - `example_customstepexpandsintobuiltins` (rejection, `unknown_step_type`, heart swap)
  - `example_cryoboxpausesdecay`
  - `m2b_logoutandserverstopabortonce` (reasons in order: `SURGEON_LOGGED_OUT`, `PATIENT_LOGGED_OUT`, `SERVER_STOPPING`)
  - `m2b_freshnesscomponentroundtripsandrejectsinvalid` (save/load, network, negative or NaN values rejected, `stay_spoiled`)
  - `m2b_lazyconversiononcontaineropenandinventorysweep`
  - `m2b_removedpatientcannotcomplete` (`patient_unavailable`, eye still natural, unlocked)
  - `m2b_throwingrevalidationdoesnotleavebodylocked`
  - `m2b_abortlistenerabortinganotherprocedureduringstop`
  - `m2b_throwingunlockstillabortseveryprocedure` (both `SERVER_STOPPING` events fire, the error is rethrown)
  - `m2b_decayresultairorunstackableissafe`
  - `m2b_abortduringstartneverlocksthesource` (a Start listener that aborts the procedure makes `start()` throw `ProcedureRejectedException` and leaves the source unlocked)
  - `example_custominputcountischeckedagainstthesource` (each custom input is one item; two inputs need two items in the source)
- **Pure-Java core.** Run `./gradlew :core:test --console=plain 2>&1 | tee -a "$VERIFY_DIR/durational-procedures-and-decay.log"`. This covers `FreshnessStateTest`, `ModelConfigLoaderTest`, `ModelConfigsTest` (per-file fallback with the exact log text, strict re-parse for client sync), `DecayTicksForPayloadTest`, `RunningProceduresTest`, and `CustomStepTest`.
- **Client only (blocked headless).** This needs a manual `./gradlew :neoforge:runClient` check in a creative world with cheats:
  - Run `/anatomica remove "anatomica:left_arm"`. The `Body Part` item that appears shows a full green bar and the tooltip `Fresh: 1200 s` (limb `24000` ticks), counting down.
  - Run `/time query gametime` (for example `T`), then `/give @s minecraft:beef[anatomica:freshness={remaining_ticks:200L,decay_rate:1.0d,last_updated:<T>L}]`. The bar drains from green to red over about 10 s, the tooltip counts `Fresh: 9 s … 0 s`, and then the beef turns into rotten flesh (inventory sweep). Repeat with the beef inside a chest: it converts when you open the chest after 10 s.
  - Survival only: with a held Totem, a mod-triggered `lethalComplication()` plays the Totem animation. There is no command for this. The example GameTests cover the logic, so this check only confirms the visuals.

## Gotchas

- Decay uses `Level#getGameTime()`. `/time set|add` changes only the day time, so freshness cannot be fast-forwarded with commands.
- The freshness bar is relative to the last checkpoint, because the component stores no original total. After a cooling change the bar restarts full, but the tooltip seconds stay exact.
- `decay_result` is checked only when an item converts, not at `/reload`. An ID that is not an item, or `minecraft:air`, logs `decay_result '<id>' is not an item; keeping spoiled stack`, and the item is not converted.
- `ProcedureStep.Custom` copies every input as a single item (`copyWithCount(1)`). To consume two items, declare two inputs.
- Spawn protection (60 ticks after join or respawn) would swallow the complication. The library resets `spawnInvulnerableTime` through a visibility-only AT (Spike 6).
- The GameTests drive logout and server stop by calling `ProcedureLifecycleEvents` handlers directly. Posting a real `ServerStoppingEvent` inside a running server would reach other mods.
- Running procedures are not persisted: a restart aborts them all with `SERVER_STOPPING`.
