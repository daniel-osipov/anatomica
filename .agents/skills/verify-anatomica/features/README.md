# Anatomica Verification Map

This directory is the maintained source for verifying user-facing and mod-consumer behavior of Anatomica. Read this index before running checks, then follow the matching feature file literally.

## Baseline preconditions

- Set `export RUN_ID="run-$(date +%s)"` and `export VERIFY_DIR="${TMPDIR:-/tmp}/verify-anatomica-$RUN_ID"` so all runtime state and proof artifacts stay outside git tracking.
- Ensure no other `:neoforge:runSmokeServer` instance is listening on TCP `25567` or `25577`.
- For server journeys, start from an empty world with `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" start`.
- Confirm readiness with `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" doctor`.
- Never drive a server instance that was not started by the current verification run.

## Driving conventions

- Treat every RCON command, Gradle command, and selector literally; pass server commands without a leading slash to `smoke_rcon.py cmd`.
- Use `--evidence "$VERIFY_DIR/<feature>.log"` (or tee Gradle/inspection output into `"$VERIFY_DIR/<feature>.log"`) so each feature keeps its own proof log alongside `$VERIFY_DIR/transcript.log`.
- Run `smoke_rcon.py stop` when done; proof files in `$VERIFY_DIR` survive cleanup.
- Add `--rerun` to every Gradle test task you use as proof (`:core:test --rerun`, `:neoforge:test --rerun`). Otherwise the build cache can restore old results (`UP-TO-DATE` / `FROM-CACHE`) and execute nothing; `cleanTest` does not prevent that. `runGameTestServer` always runs.
- GameTest runs log passing tests only as a total (`All N required tests passed`). Test names listed in feature files say what the total covers; they never appear in the log unless a test fails. A `[EVENTBUS] Exception caught during firing event: validate hook failed` stack trace in `:neoforge:runGameTestServer` is expected: `LifecycleAndDecayGameTests` throws it on purpose to prove a broken listener is isolated. Judge the run by the total and the Gradle exit code.

## Proof and skip reporting

- Capture both the action (server boot, `/reload`, Gradle compile/test/jar) and a second read-only check (`latest.log`, `zipfile -l`, `list`).
- Report each feature as `pass`, `fail`, or `blocked` with exact artifact paths under `$VERIFY_DIR`.
- Client-only behavior (rendering, audio, HUD overlays, 3D GUI) cannot be driven via RCON; report it `blocked` (headless server has no client renderer) until `./gradlew :neoforge:runClient` testing covers it. [HUD, radial menu, hotkeys, and zoom](./hud-radial-zoom.md) shows how to script a client on an invisible display.

## Feature entry contract

Each feature file begins with an H1 title and one summary paragraph, followed by exactly four H2 sections in order:

1. `Sub-features` — short IDs and one line per behavior.
2. `How to get to it (user POV)` — player, operator, or consumer-mod-author entry points.
3. `Driving it with <harness>` — `Preconditions:` followed by labeled action/verification steps (including at least one negative/edge path).
4. `Gotchas` — traps discovered during testing.

## Features (M0–M10)

- [Server boot and mod loading](./server-boot-and-mod-loading.md) covers headless NeoForge 1.21.1 server startup with `anatomica` + `anatomica_example`, `AnatomicaApi.isAvailable()` ordering, `/reload`, and double-start isolation refusal.
- [API boundary and packaging](./api-boundary-and-packaging.md) covers `compileOnly :api` enforcement on `:example`, `-Xdoclint:all` Javadoc, zero internal/core leakage into `anatomica-api-*.jar`, and complete bundling inside `anatomica-neoforge-*.jar`.
- [Core merge and AT runtime](./core-merge-and-at-runtime.md) covers pure Java composable JSON patch merging (`ComposableJsonMergeTest`), visibility-only Access Transformer verification (`LivingEntityRenderer.layers`), and deterministic placeholder texture generation.
- [Body model, datapack schema, and commands](./body-model-and-commands.md) covers M1 data-driven natural body & model loading, `/reload`, `/anatomica inspect` & `set`, and API-only consumer GameTests.
- [Datapack validation](./datapack-validation.md) covers the reading rules all datapack files share: whole numbers, `null`, extreme numbers, field paths in errors, unnamed or malformed files, and the fallback while the rest still loads.
- [Legless hitbox, split sync, and Storage Format v1 persistence](./legless-hitbox-and-sync-persistence.md) covers Storage Format v1 NBT/JSON parity, split owner/appearance wire privacy, death/clone rules, and legless hitbox/locomotion modifiers.
- [Implants and procedures](./implants-and-procedures.md) covers M2a implant/slot-category datapacks with targeted `implant_patches/`, conditions (built-in and custom `anatomica:condition_type`), the Procedure API (validate → start → complete with cascades), implant and body-part items, and the `install`/`remove`/`validate`/`marker`/`data dump` commands.
- [Helpers for consumer mods](./consumer-mod-helpers.md) covers the 0.2.0 additions for mod authors: `places`, `isFree`, `attach`/`detach`, `lostFunctions`, the implant field `item`, and `on_death.mob`.
- [Durational procedures and decay](./durational-procedures-and-decay.md) covers M2b running procedures (progress, auto-abort on death/logout/server stop), lethal complications through the vanilla Totem path with `ProcedureEvent.Totem` modes, custom `anatomica:procedure_step_type`s, lazy `anatomica:freshness` decay with cooling and in-place conversion, and `model/decay.json`/`model/procedure.json` with `data dump decay|procedure`.
- [Effects, resources, and time](./effects-resources-time.md) covers M3 effect blocks and custom `anatomica:effect_type` actions, transient attributes and owned mob effects, hooks, `disable`, `allocation`/`pool` resources with overflow tiers and depletion, maturation with `extract`, the `anatomica:cooldown` condition, active abilities (keys, radial menu, server-side validation), and the runtime commands.
- [Deficits, death, and corpse](./deficits-death-corpse.md) covers M4 data-driven deficit rules (`priority`/`replaces`, `deficit_patches/`), server enforcement (locked slots, main-arm swap, two-handed items, armless headbutt/mouth slot, digestion), Creative/Spectator suspension, vital grace timers with `vital_failure`, `prevent_death`/`on_death` routing and `ImplantDeathEvent`, the `anatomica:corpse` entity and `CorpseService`, and the `die`, `corpse clear`, and `data dump deficit|corpse` commands.
- [Visible implants](./visible-implants.md) covers M5 implant `visual` blocks (skin-format replacement textures, JSON cuboids) and body part `render_bone`, appearance privacy (`BodyView.visibleImplants()`), foreign-skin and replacement limb rendering in third/first person and on corpses, the client `RegisterBodyPartLayersEvent` API, 3D limb body part items, and the `[rendering]` client config.
- [Uninstallation](./uninstallation.md) covers Spike 13 / SPEC §19.2: removing `anatomica_example` (implants preserved, ignored, restored on re-add) and then Anatomica itself (no `anatomica*:` residue in player data, entities, items or `options.txt`), with three isolated `:spikes:runSpike13*` client runs and the `spikes/scripts/spike13.py` NBT/Anvil residue scanner. The live journey is client-only.
- [Body GUI, inspection sessions, and HUD](./body-gui-inspection-hud.md) covers M6 inspection sessions (`api.inspection`, viewer-only full-body sync, lifecycle and rejects), the `BodyWidget` (picking with `gui_marker` eyes/ears, ghost limbs, selection rules, part list and detail panel), the example inspector, and the `[hud]` cooldown/resource HUD. Sessions are GameTested; widget and HUD are client-only.
- [Vital parts, drowning, item round-trip, and reset](./vital-drowning-item-roundtrip-reset.md) covers M6.1: the `vital` deficit flag, respawn restore of vital parts (heart, lungs) and the `permanent_on_vital` error, drowning without lungs (`anatomica:no_breathing` via `LivingBreatheEvent`), whole-item implant round-trip (`ItemService.implantComponent()`, `anatomica:implant_state` carrying charge, maturation, cooldowns and hotkeys), and `/anatomica reset [<target>] [--markers]`.
- [Effects 2.0](./effects-2.md) covers M7: inactive reasons (`ImplantInactiveEvent`, `add/removeInactiveReason`, `on_inactive`/`on_active`), server-only `requirements` with vanilla predicates, the new action set (`run_function`, vanilla-codec `play_sound`/`spawn_particles`), `effect_immunity`, `damage_types` and `on_incoming_damage` (scale/cancel/reflect), lifecycle hooks, toggle abilities with drain, level-based values with `stacking: scaled`, and reasons/toggles on the implant item (example `reflex_plating`, `night_lens`).
- [Power, items and data surgery](./power-items-surgery.md) covers M8: upkeep with `unpowered` and restart thresholds, free power in Creative, `max_attribute`, variants, implant tag files, `items` bindings, `on_death` drop chance and `keep_implants`, `applyInstant` with `ProcedureCause`, and the guarded `anatomica:procedure` action.
- [Skin and concealment](./skin-and-concealment.md) covers M9a: removable skin with `integument`, `no_skin` and `damage_taken` (`model/skin.json`), the skinless look, and `anatomica:conceal` with the server-side appearance filter (example `synthskin`, `holo_sleeve`).
- [HUD, radial menu, hotkeys, and zoom](./hud-radial-zoom.md) covers M9b: free hotkeys (`ability bind <key>`), `model/view.json` and `model/hud.json`, `fov`/`zoom`/`hud` validation, notifications, and the client journeys on an invisible display.
- [Mob bodies](./mob-bodies.md) covers M10: `mob_loadout` files rolled at spawn, `AnatomicaApi.mobBodies()` with `MobBodyAssignEvent`, effects, hooks and upkeep on mobs, conversion, implants in mob loot, `mob assign|clear`, how mobs look to players (GameTests for the packets, a client journey for the picture), and the legless hitbox.
- [A player's life with simulated players](./player-life-with-bots.md) covers the server journeys that need a player across M1–M8: permissions, install, ability cooldown, relog, combat, legless walking, grace death, corpse, missing parts, respawn and server restart, driven by `bot_journey.py`, and how bodies look to a real client (`bot_view.py`).
