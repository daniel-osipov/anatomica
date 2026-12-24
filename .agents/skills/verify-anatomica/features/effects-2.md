# Effects 2.0: inactive reasons, requirements, hooks, toggles, copy-count scaling

Verify M7: implant instances are inactive while they have at least one **inactive reason**; effect blocks can carry server-only **`requirements`** (body condition and vanilla predicates); the new **action set** (incl. `run_function`, and `play_sound`/`spawn_particles` decoded with the vanilla codecs) and `effect_immunity`; **damage hooks** with `damage_types` and the before-damage hook `on_incoming_damage` (`scale`/`add`/`cancel`/`reflect`); **lifecycle hooks**; **toggle abilities** with drain; **level-based values** with `stacking: scaled`. Example content: `anatomica_example:reflex_plating` and `anatomica_example:night_lens`.

## Sub-features

- `m7-datapack-load` loads `reflex_plating` and `night_lens`, the predicate `anatomica_example:crouching` (`data/anatomica_example/predicate/`) and the functions `plating_removed`, `lens_offline`, `lens_online`. A broken M7 definition is skipped with an error that names the file and field.
- `inactive-reasons` covers `RuntimeService.addInactiveReason/removeInactiveReason` (open or timed), `ImplantInactiveEvent.Start` (cancelable) and `End(EXPIRED|REMOVED)` per reason, `on_inactive` only when the first reason arrives, `on_active` only when the last one leaves, and `anatomica:unpowered`/`anatomica:toggled_off` refused as library-managed. `anatomica:disabled` may be added open-ended (`OptionalInt.empty()`) and is then persisted in `inactive_reasons` (a timed one stays in `disabled_until_world_time`), so a relog does not clear it. `/anatomica inspect` prints `(inactive=<reason>@<until|open>,...)` per implant, and the `Implant Runtime` line prints `inactive=<reasons>`.
- `requirements` covers continuous blocks re-checked on each runtime poll and hooks checked when they fire. The predicate ID is resolved at test time. Requirements are stripped from the client projection.
- `incoming-damage` covers `on_incoming_damage` filtered by `#minecraft:is_projectile`. Results apply before i-frames and armor; actions and reflect apply only to hits that land. Reflect is thorns damage to the attacker.
- `stacking` covers two `reflex_plating` copies with `stacking: scaled`: one contribution at level 2 (`lookup` → 0.25), not 0.25 × 0.25.
- `lifecycle-hooks` covers `on_install` (luck), `on_remove` (`run_function` tags the holder), `on_inactive`/`on_active` (tag and untag), and `on_respawn` (not after the End exit).
- `toggles` covers `night_lens`/`lens`: initially off; switching on costs energy and starts the cooldown; while on it drains 0.25/tick, gives night vision, and blocks blindness/darkness (`effect_immunity`); `setToggle` changes the state without costs; a depleted pool switches it off; `AbilityEvent.Toggled` fires on every change. HUD and radial menu show `ON`/`OFF`.
- `toggle-starvation` covers a draining toggle that must never run on an empty pool. Switching on returns `INSUFFICIENT_RESOURCES` (naming the pool) when the costs would leave a drained pool empty while it keeps losing energy. A toggle that is already on at an empty, losing pool (through `setToggle` or `initially: "on"`) is switched off at once since M8, which posts `Toggled(false)` right after `Toggled(true)`.
- `item-carry` covers running inactive reasons and toggle states travelling on a removed implant's `anatomica:implant_state` and coming back on reinstall; death drops carry no reasons.
- `toggle-persistence` covers a toggle that is still on after a relog and on a removed implant's item. NBT stores `true` as the number `1`, which was once read back as off.

## How to get to it (user POV)

- Datapack authors use the blocks in `data/<ns>/anatomica/implant/*.json` (see `docs/guides/getting-started-datapacks.md`, "Reactive effects, requirements and toggles") and reference predicates from `data/<ns>/predicate/`.
- Mod authors call `AnatomicaApi.runtime().addInactiveReason/removeInactiveReason/setToggle/toggleState` and listen to `ImplantInactiveEvent` and `AbilityEvent.Toggled`. `activateAbility` returns `INACTIVE` / `REQUIREMENTS_NOT_MET`.
- Players install `night_lens` in a torso bay, bind `lens` in the radial menu, and press it to switch night vision on and off.
- Operators see reasons in `/anatomica inspect` and run `/anatomica disable|enable` (reason `anatomica:disabled`).

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository (`mkdir -p "$VERIFY_DIR"`).
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start`, and `doctor` exited `0`.

- **Verify data load.** Run `grep "Loaded Anatomica data:\|Skipping implant" neoforge/run-smoke/logs/latest.log | tee -a "$VERIFY_DIR/effects-2.log"`. Expect `17 implants` and no `Skipping implant` line.
- **Predicate and functions are registered.** Run each with `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/effects-2.log" "<command>"`:
  - `execute if predicate anatomica_example:crouching` → `Test failed` (known predicate; RCON has no `this` entity).
  - `function anatomica_example:lens_online` → `Running function anatomica_example:lens_online`.
  - Negative: `execute if predicate anatomica_example:missing` → `Failed to parse structure: Failed to get element ResourceKey[minecraft:predicate / anatomica_example:missing]`. Negative: `function anatomica_example:missing` → `Unknown function anatomica_example:missing`.
- **Negative path: broken M7 definitions are skipped.** Run:
  ```bash
  S=.agents/skills/verify-anatomica/scripts/smoke_rcon.py
  D=neoforge/run-smoke/world/datapacks/verify_broken_m7
  mkdir -p "$D/data/verify/anatomica/implant"
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' '{"kind":"extension","slot_categories":["anatomica_example:torso_mount"],"effects":{"f":{"type":"anatomica:provides_function","function":"anatomica:circulation","requirements":{"predicates":"anatomica_example:crouching"}}}}' > "$D/data/verify/anatomica/implant/bad_req.json"
  printf '%s' '{"kind":"extension","slot_categories":["anatomica_example:torso_mount"],"effects":{"t":{"type":"anatomica:active_ability","mode":"toggle","controls":["missing"]}}}' > "$D/data/verify/anatomica/implant/bad_toggle.json"
  printf '%s' '{"kind":"extension","slot_categories":["anatomica_example:torso_mount"],"effects":{"h":{"type":"anatomica:on_jump","actions":{"s":{"type":"anatomica:play_sound","sound":"minecraft:block.anvil.land"}}}}}' > "$D/data/verify/anatomica/implant/bad_sound.json"
  printf '%s' '{"kind":"extension","slot_categories":["anatomica_example:torso_mount"],"effects":{"h":{"type":"anatomica:on_damage_taken","scale":0.5}}}' > "$D/data/verify/anatomica/implant/bad_result.json"
  python3 -I $S --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/effects-2.log" reload
  sleep 4
  grep "verify:\|Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tail -5 | tee -a "$VERIFY_DIR/effects-2.log"
  rm -rf "$D" && python3 -I $S --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/effects-2.log" reload
  ```
  Expect four `Skipping implant` errors:
  - `verify:bad_req` at field `effects.f.requirements`: `provides_function takes no requirements; gate it with conditions, toggles or inactive reasons`
  - `verify:bad_result` at `effects.h`: `Only on_incoming_damage sets cancel, scale, add or reflect`
  - `verify:bad_sound` at `effects.h.actions.s`: `No key pitch in MapLike[...]; No key volume in MapLike[...]`. This message comes from the vanilla `PlaySoundEffect` codec.
  - `verify:bad_toggle` at `effects.t.controls`: `Unknown effect key 'missing'`

  The `Loaded Anatomica data:` line still reports `17 implants`.
- **In-engine GameTests.** Stop the server, then run `set -o pipefail; ./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/effects-2.log"`. Expect `All 154 required tests passed :)`, exit code `0`, and one log line `Spike 14: predicate requirement <n> ns/test, plan rebuild <n> us` (about 1.5 µs and 20–24 µs on the dev machine). The M7 tests are:
  - `m7_platingneedscrouchscalesandreflects`: standing loses the full 4.0 and the attacker is untouched. Crouched loses 2.0, and the zombie attacker is hurt by reflect. Generic damage passes the projectile filter untouched.
  - `m7_scaledstackingcountscopiesonce`: two copies, crouched, lose 1.0.
  - `spike14_requirementcost`: the cost log line above.
  - `m7_invulnerabilityframesholdbackactionsandreflect`: a hit that the i-frames swallow runs no action and reflects nothing; a stronger one does both.
  - `m7_acancelledhitstillreflects`: the holder loses nothing, the attacker is hurt.
  - `m7_actionschangetheholder`: exact results of `heal`, `air`, `food`, `impulse` (relative to the look) and `ignite`.
  - `m7_onrespawnrunsafteradeathonly`: runs after a death with `keepInventory`, not after leaving the End.
  - `m7_damagefromonattackdoesnottriggeritagain`: extra damage from `on_attack` runs the hook once per attack.
  - `m7_damagehooksdonotanswertheirowndamage`: recoil from `on_incoming_damage` or `on_damage_taken` runs the hook once.
  - `m7_twoholdersthathitbackend`: two players whose hooks hit back do not loop (this was a `StackOverflowError`).
  - `example_m7_onremoverunsfunction`: removal tags the holder with `anatomica_example.plating_removed`.
  - `example_m7_lenstoggledrainsandshields`: covers off → on → cooldown → `setToggle` → depletion switch-off and the `Toggled` sequence `true,false,true,false`.
  - `example_m7_inactivereasonsandlifecycle`: an open `anatomica_example:emp` reason plus `disable`. `on_inactive` fires once and `on_active` only after the last reason. `unpowered` is refused. The `End` events are `REMOVED:false`, then `REMOVED:true`.
- **Relog and item, with a simulated player.** Stop the smoke server, then run `python3 -I $HOME/.claude/skills/playtest/scripts/playtest.py run effects-2/a-switched-on-ability-stays-on` from the repository root. Expect `PASS`, exit code `0` and an `Evidence:` folder outside the repository. The scenario is in `scenarios/saved_state.py`.
- **Pure Java.** `set -o pipefail; ./gradlew :core:test --rerun --console=plain 2>&1 | tee -a "$VERIFY_DIR/effects-2.log"`. Expect the log to show `> Task :core:test` without `UP-TO-DATE` or `FROM-CACHE`. Without `--rerun`, the build cache can restore old results and execute nothing, and `cleanTest` does not prevent that. The run covers `LevelValueTest`, `InactiveMathTest`, `EffectParserM7Test`, `EffectPlanM7Test`, `IncomingDamageTest`, `ToggleTest` (incl. `aDrainingToggleCannotSwitchOnIntoAnEmptyPool`, `thePollSwitchesOffAToggleStarvedAtAnEmptyPool`), `ImplantRoundTripTest` (`inactiveReasonsAndTogglesTravelWithTheItem`), `BodyStorageV1Test` (reasons/toggles round-trip, `anOpenEndedDisableSurvivesSaving`), `DeathRouterTest` (`deathClearsEveryInactiveReasonButKeepsToggles`), `DeathPreventionTest` (`failingRequirementsDoNotSave`) and `ClientDataPackTest` (requirements stripped).
- **Client-only (blocked headless).** Needs a manual `./gradlew :neoforge:runClient` check, not yet run for M7:
  - `/anatomica install anatomica_example:night_lens` (operator), then hold `R`: the radial entry reads `Night Lens OFF`. Bind and press it: night vision on, the HUD row shows `ON`, energy drains.
  - Splash a blindness potion while it is on: no blindness.
  - Negative: switch the lens off, run `/anatomica resource anatomica_example:energy set 0`, then `/anatomica ability activate "anatomica_example:night_lens" anatomica_example:lens`. The reply ends in `-> INSUFFICIENT_RESOURCES` and the lens stays `OFF`.
  - `/anatomica disable "anatomica_example:night_lens" 100`: the body widget's torso panel lists `Inactive implants` with `(disabled)`, and the HUD row shows `inactive`.
  - Install `reflex_plating` and crouch while a skeleton shoots you: about half damage, and the skeleton takes thorns damage.

## Gotchas

- `BodyStorageV1Test` and `ImplantRoundTripTest` stay in JSON, where `true` is still `true`. Only `BodyNbtCodecsTest`, `ImplantStateCodecsTest` (`:neoforge:test`) and the relog scenario go through NBT.
- No command reaches `setToggle` or an open-ended reason, and energy regenerates between typed commands, so the exact boundary ("costs leave 0"), the switch-off after an API switch-on, and the persistence of an open `anatomica:disabled` are proven only by the `ToggleTest` and `BodyStorageV1Test` cases listed under **Pure Java**. `/anatomica inspect` would show such a reason as `(inactive=anatomica:disabled@open)`.
- Toggle starvation is decided per pool as "empty and losing" (`current <= 0` and net rate `< 0` with the toggle on). A toggle whose drain is covered by regeneration may switch on from an empty pool. Since M8 every runtime change settles the pools immediately (`RuntimeServiceImpl.commit`), so an API switch-on into an empty, losing pool is `OFF` again when `setToggle` returns, although `setToggle` returned `true`.

- RCON has no player or entity: every predicate with `entity: this` fails (`Test failed`), and `@s` in a function selects nothing. Holder-side journeys are only driven by the GameTests.
- `Player.hurt` scales damage from non-player living attackers by difficulty **before** `LivingIncomingDamageEvent`. The GameTest level is `NORMAL` (factor 1). On other difficulties, absolute damage expectations change but the ratios stay.
- Mock players start with `spawnInvulnerableTime = 60`. Only internal GameTests can reset it (access transformer), so damage journeys live in `M7GameTests`, not in the API-only example.
- `anatomica:disabled` may be added through `addInactiveReason` (open-ended disable). Only `unpowered` and `toggled_off` are library-managed and refused.
- `on_incoming_damage` results apply even to hits blocked by i-frames, but actions and reflect do not: always reset `invulnerableTime = 0` between hits in a test.
- `play_sound` needs `volume` and `pitch` (vanilla codec); `spawn_particles` follows the vanilla `SpawnParticlesEffect` JSON shape.
