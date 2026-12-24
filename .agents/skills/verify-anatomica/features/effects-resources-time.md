# Effects, resources, and time

Verify that Anatomica turns implant `effects` into transient attribute modifiers, owned mob effects, event hooks, and active abilities; tracks `allocation` and `pool` resources with overflow tiers; runs `world_time`/`play_time` clocks for disables, maturation, cooldowns, and the `anatomica:cooldown` condition; and exposes it all through `RuntimeService`, `BodyView`, events, commands, and the ability keys and radial menu.

## Sub-features

- `effect-datapack-load` parses built-in effect blocks and `anatomica:effect_type` actions; an unregistered external attribute or mob effect is skipped with a warning (Spec 8.1), not an error.
- `resource-datapack-load` loads `anatomica/resource/` + `resource_patches/`, skipping each invalid file with an error that names file and field; `model/runtime.json` and `model/abilities.json` load with last-known-good fallback.
- `continuous-effects` applies `anatomica:effect/<instance>/<key>` and `anatomica:resource/<ns>/<path>/<tier>/<key>` modifiers and refreshed, finite mob effects; disabling, uninstalling or leaving a tier removes them at once; reconciling an unchanged plan is a no-op.
- `disable` (`RuntimeService.disable/enable`, `/anatomica disable|enable`) adds/removes the inactive reason `anatomica:disabled` and fires `ImplantInactiveEvent.Start` (cancelable) and `End(EXPIRED|REMOVED)` exactly once (the deprecated `ImplantDisableEvent` still fires too). Other inactive reasons and toggles are in [`effects-2.md`](./effects-2.md).
- `resources` covers allocation `used/max/tier` and the lazy pool, which checkpoints on every rate change; `ResourceDepletedEvent` fires once on the >0→0 crossing; allocations cannot be set.
- `maturation` covers `play_time`/`world_time` counters, `MaturationStageReachedEvent` once per stage, and the `extract`/`reset_maturation` procedure steps.
- `abilities` covers hotkeys, `mid_air_jump`, `attack`, and server-detected `double_sneak`; cooldowns persist in `ability_cooldowns`; the server rate-limits and validates packets; `AbilityEvent.Activate` is cancelable.

## How to get to it (user POV)

- Datapack authors add `effects`, `resources`, and `maturation` to `data/<ns>/anatomica/implant/*.json`, plus `data/<ns>/anatomica/resource/*.json` (see `anatomica_example`: `energy` pool, `capacity` allocation with `strain`/`psychosis` tiers).
- Mod authors register actions with `DeferredRegister.create(AnatomicaRegistries.EFFECT_TYPE, modId)`, call `AnatomicaApi.runtime()`, and listen to the `api.runtime` events.
- Operators run `/anatomica disable "<ref>" <ticks> [target]`, `enable "<ref>"`, `maturation "<ref>" set <ticks> [counter] [target]`, `resource <id> set <value> [target]`, `ability activate|bind|unbind ...`, and `data dump resource|runtime|abilities`. `inspect` adds the `Resources`, `Implant Runtime` and `Hotkeys` lines and lists every `anatomica:*` modifier.
- Players hold `R` for the radial menu, hover an ability and press a key to assign it, and right-click to clear it (see `hud-radial-zoom.md`).

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository (`mkdir -p "$VERIFY_DIR"`).
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start`, and `doctor` exited `0`.

- **Verify data load.** Run `grep "Loaded Anatomica data:\|Skipping effect" neoforge/run-smoke/logs/latest.log | tee -a "$VERIFY_DIR/effects-resources-time.log"`. Expect `17 implants, 1 implant patches, 2 resources` and exactly one WARN line: `Skipping effect 'effects.plating' in 'anatomica_example:anatomica/implant/cyber_arm.json': attribute 'combat_overhaul:slash_resistance' is not registered (optional external attribute)`.
- **Dumps.** Run `cmd --evidence "$VERIFY_DIR/effects-resources-time.log"` with `anatomica data dump resource` (expect `anatomica_example:capacity[allocation,base_max=8.0,tiers=[strain>0.0, psychosis>3.0]], anatomica_example:energy[pool,base_max=20.0,regen=0.02,initial=max,max_attribute=anatomica_example:max_energy]`), `anatomica data dump runtime` (expect `RuntimeConfig[pollIntervalTicks=20, mobEffectDurationTicks=300, mobEffectRefreshBelowTicks=220]`), and `anatomica data dump abilities` (expect `AbilityConfig[doubleSneakWindowTicks=8, minActivationIntervalTicks=4]`).
- **Command tree.** `help anatomica` lists `disable <ref> <ticks> [<target>]`, `enable <ref> [<target>]`, `maturation <ref> set <value> [<counter>]`, `resource <resource> set <value> [<target>]`, `ability (activate|bind|unbind)`, and `data dump (...|resource|runtime|abilities|power|...)`.
- **Negative path — no player via RCON.** `anatomica disable "anatomica_example:battery" 20` and `anatomica resource anatomica_example:energy set 5` both answer `A player is required to run this command here`.
- **Negative path — broken resource JSON is skipped.** Run:
  ```bash
  D=neoforge/run-smoke/world/datapacks/verify_broken_res
  mkdir -p "$D/data/verify/anatomica/resource"
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' '{"mode":"pool","base_max":-5}' > "$D/data/verify/anatomica/resource/bad.json"
  printf '%s' '{"mode":"allocation","base_max":4,"overflow_tiers":{"x":{"above":0,"effects":{"f":{"type":"anatomica:provides_function","function":"anatomica:circulation"}}}}}' > "$D/data/verify/anatomica/resource/bad_tier.json"
  python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/effects-resources-time.log" reload
  sleep 4
  grep "verify:\|Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tail -3 | tee -a "$VERIFY_DIR/effects-resources-time.log"
  rm -rf "$D" && python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/effects-resources-time.log" reload
  ```
  Expect `Skipping resource 'verify:bad': ... at field 'base_max': Expected a finite number >= 0` and `Skipping resource 'verify:bad_tier': ... at field 'overflow_tiers.x.effects.f.type': Effect type 'anatomica:provides_function' is not allowed here`, and the `Loaded Anatomica data:` line still reports `2 resources`.
- **In-engine GameTests.** Stop the server, then run `./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/effects-resources-time.log"`. Expect `All 154 required tests passed :)`, including:
  - `m3_runtimecommandsandinspect`: disable, enable, `resource set`; an allocation `set` fails; `maturation set` hits stage 2; ability bind, activate, then cooldown; `inspect`; the dumps.
  - `m3_abilitypacketsrejectabuse`: a foreign instance, a malformed ID, a bad slot, the rate limit, and a spectator.
  - `m3_doublesneakisdetectedserverside`.
  - `m3_reconcileisidempotent`.
  - `example_m3_*`: modifiers follow install, disable and removal; disable expiry fires `End` once; the depletion listener shuts the chip down; overflow tiers apply and clear; ability results and bindings; the custom `anatomica_example:leap` action; maturation stages, `extract`, and the `anatomica:cooldown` condition.
- **Pure Java.** `./gradlew :core:test --console=plain` (`EffectParserTest`, `EffectPlanTest`, `ResourceMathTest`, `ResourceJsonLoaderTest`, `MaturationMathTest`, `InactiveMathTest`, `AbilityTest`, `RuntimeTickTest`, `ProcedureEngineM3Test`, `ClockKindTest`, `BodyRuntimeTest`), and `./gradlew :neoforge:test` (`BodyNbtCodecsTest` round-trips `ability_cooldowns`).
- **Client-only (blocked headless).** Needs a manual `./gradlew :neoforge:runClient` check (not yet run for M3):
  - Install `cyber_arm` on your right arm.
  - Hold `R`: the radial menu shows `overdrive`. Hover it and press `G`; the entry shows `G`. Move to the middle and release `R`.
  - Press `G`: you get Strength, and the radial menu shows a cooldown.
  - With `overclock_chip` installed, jumping in mid-air leaps.
  - With `battery` installed, double sneaking gives Speed II.
  - Attacking with an `arm_blade` sometimes withers the target.
  - Relog keeps bindings, cooldowns and disabled state.
- **Playtest scenarios.** From the repository root, run `python3 -I $HOME/.claude/skills/playtest/scripts/playtest.py run effects-resources-time`. They cover abilities on a double sneak, on an attack and on a jump in mid-air.

## Gotchas

- RCON has no player, so every runtime command needs a `target`. On an empty smoke server they are only driven by `m3_runtimecommandsandinspect`.
- `ref` is a quoted string like in `remove`: `anatomica disable "anatomica_example:battery" 100`.
- Mock GameTest players only tick runtime (`RuntimeTicker`, double sneak, `on_tick`) when the test calls `sp.doTick()`. Their `play_time` stays 0 unless ticked.
- `world_time` is overworld game time in every dimension. Several API calls in one test tick share the same `now`, which is why pool values in tests are exact.
- The ability rate limit (`min_activation_interval_ticks`) is per player and ability, and separate for activations and binds. Packets inside the window are dropped silently (debug log).
- The example energy pool has `base_max` 20 so the overclock chip (blocked next to a battery by its custom condition) can still drain it to 0.
- Two sneak taps need a real pause (`key:Shift_L sleep:0.1 key:Shift_L`). With 50 ms between them the server saw only 17 of 20 double sneaks, because release and press can fall inside one tick.
