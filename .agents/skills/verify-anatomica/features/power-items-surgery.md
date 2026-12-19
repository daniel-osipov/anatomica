# Power, items and data surgery: upkeep, variants, item bindings, drop chance, instant procedures

Verify M8: implants with **`upkeep`** lose power by priority when a pool runs empty (`anatomica:unpowered`) and restart at `restart_above`; pools are free in Creative/Spectator and can grow through a **`max_attribute`**; implants have **variants**, **tag files** and **`items`** bindings; `on_death` routes take a **drop chance** and `keep_implants` decouples implants from `keepInventory`; code and JSON can run **instant procedures** with a **`ProcedureCause`**. Example content: `anatomica_example:pulse_heart`, `spider_eye`, `escape_rig`, battery variant `scavenged`, attribute `max_energy`.

## Sub-features

- `m8-datapack-load` loads 16 implants, `model/power.json`, `model/death.json` and `tags/anatomica/implant/mechanical.json`. Broken M8 definitions are skipped with an error that names the file and field; a broken variant drops only that variant.
- `power-upkeep` covers shedding in the exact tick the pool runs empty, no restart below `restart_above`, a relog that does not restart anything, and events that `ImplantInactiveEvent.Start` cancellation cannot stop. An unpowered heart starts the grace timer.
- `free-power` covers Creative and Spectator: no pool is consumed, nothing is unpowered, and the time there is not charged afterwards.
- `max-attribute` covers gear that raises a pool's max, and a pool that is not clamped by a relog.
- `variants-and-items` covers install and removal of a variant, an unknown variant that behaves like the base, and a named spider eye that goes in and comes back as the same item.
- `drop-chance` covers the roll before `ImplantDeathEvent`: chance 0 gives `DESTROY`, chance 1 gives the route.
- `instant-procedures` covers `applyInstant` with unacknowledged warnings (rejected), mod-defined causes, `ProcedureItemSink.dropAt`, and the cause `command` for library commands.
- `procedure-action` covers surgery from hooks and abilities, and its refusals: fatal without `allow_fatal`, locked body, lifecycle hooks and hooks they trigger.

## How to get to it (user POV)

- Datapack authors use `upkeep`, `variants`, `items`, `on_death` chances and `anatomica:procedure` (see `docs/guides/getting-started-datapacks.md`, sections 2 and 3).
- Mod authors call `AnatomicaApi.procedures().applyInstant(...)` and read `ProcedureEvent.cause()` (see `docs/guides/getting-started-mod-authors.md`, section 4).
- Operators run `/anatomica data dump power|death` and `/anatomica install <implant> variant <variant>`.
- Players install `escape_rig` in a torso bay, bind `Sever Arm` in the radial menu and press it.

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository (`mkdir -p "$VERIFY_DIR"`).
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start`, and `doctor` exited `0`.

- **Verify data load.** Run `grep "Loaded Anatomica data:\|Skipping implant" neoforge/run-smoke/logs/latest.log | tee -a "$VERIFY_DIR/power-items-surgery.log"`. Expect `16 implants` and no `Skipping implant` line.
- **Dump the tuning.** Run each with `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/power-items-surgery.log" "<command>"`:
  - `anatomica data dump power` → `Power: PowerConfig[defaultRestartAbove=0.25, maxCatchUpSteps=4096]`.
  - `anatomica data dump death` → `Death: DeathConfig[keepImplants=FOLLOW_KEEP_INVENTORY]`.
  - `anatomica data dump implant anatomica_example:pulse_heart` → has `upkeep`, and the tag `anatomica:mechanical` that only the tag file provides.
- **Negative path: broken M8 definitions are skipped.** Run:
  ```bash
  R=.agents/skills/verify-anatomica/scripts/smoke_rcon.py
  D=neoforge/run-smoke/world/datapacks/verify_broken_m8
  I=$D/data/verify/anatomica/implant
  mkdir -p "$I" "$D/data/verify/tags/anatomica/implant"
  B='"kind":"extension","slot_categories":["anatomica_example:torso_mount"]'
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' "{$B,\"upkeep\":{\"resource\":\"anatomica_example:energy\",\"per_tick\":0.1,\"restart_above\":2}}" > "$I/bad_upkeep.json"
  printf '%s' "{$B,\"on_death\":{\"no_keep_inventory\":{\"route\":\"keep\",\"chance\":0.5}}}" > "$I/bad_chance.json"
  printf '%s' "{$B,\"effects\":{\"h\":{\"type\":\"anatomica:on_jump\",\"actions\":{\"op\":{\"type\":\"anatomica:procedure\",\"steps\":[{\"type\":\"extract\"}]}}}}}" > "$I/bad_step.json"
  printf '%s' "{$B,\"variants\":{\"v\":{\"kind\":\"replacement\"}}}" > "$I/bad_variant.json"
  printf '%s' "{$B,\"items\":[\"minecraft:spider_eye\"]}" > "$I/eye_thief.json"
  printf '%s' '{"values":["verify:nothing","#verify:loop"]}' > "$D/data/verify/tags/anatomica/implant/loop.json"
  python3 -I $R --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/power-items-surgery.log" reload
  sleep 5
  grep "verify:\|Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tail -9 | tee -a "$VERIFY_DIR/power-items-surgery.log"
  rm -rf "$D" && python3 -I $R --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/power-items-surgery.log" reload
  ```
  Expect:
  - `Skipping implant 'verify:bad_chance'` at `on_death.no_keep_inventory`: `chance works only with "drop" and "corpse"`
  - `Skipping implant 'verify:bad_step'` at `effects.h.actions.op.steps[0].type`: `Unknown or unsupported step type 'extract'; ...`
  - `Skipping implant 'verify:bad_upkeep'` at `upkeep`: `restart_above must be in (0, 1], was 2.0`
  - `Skipping variant 'v' of implant 'verify:bad_variant'`
  - `Implant tag 'verify:loop' names unknown implant 'verify:nothing'` and `... is part of a cycle through '#verify:loop'`
  - `Item 'minecraft:spider_eye' is claimed by implants 'anatomica_example:spider_eye' and 'verify:eye_thief'; using 'anatomica_example:spider_eye'`

  The `Loaded Anatomica data:` line reports `18 implants` (`bad_variant` and `eye_thief` load), and `16 implants` again after the cleanup reload.
- **In-engine GameTests.** Stop the server, then run `set -o pipefail; ./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/power-items-surgery.log"`. Expect `All 140 required tests passed :)` and exit code `0`. The M8 tests live in `M8GameTests` (power), `M8ProcedureGameTests` (procedures, causes, refusals, drop chance, `on_death`), `ExampleItemsGameTests` and `ExampleSurgeryGameTests` (API only).
- **Pure Java.** `set -o pipefail; ./gradlew :core:test --rerun --console=plain 2>&1 | tee -a "$VERIFY_DIR/power-items-surgery.log"`. Covers `PowerMathTest` (incl. the comparison with a tick-by-tick reference over random bodies, Spike 16), `ImplantVariantTest`, `ProcedureActionTest` and the `on_death` chance and `keep_implants` cases in the death tests.
- **Client-only (blocked headless).** Needs a manual `./gradlew :neoforge:runClient` check; last done for M8 on 2026-12-15:
  - `/anatomica install anatomica_example:battery variant scavenged`: the implant is named `... (Scavenged)` in the item tooltip (the body widget shows the base name), and the energy bar grows by 10 instead of 30.
  - `/anatomica install anatomica_example:pulse_heart`, then `/anatomica resource anatomica_example:energy set 0`: the heart is listed as inactive and the grace timer runs. Set the energy to 10 to restart it.
  - Without a battery the heart does not come back: the innate regeneration reaches about 4 of the 5 energy it needs before the 10 s grace time ends. With a battery it restarts after about 9 s. The bar rises in both cases, because an unpowered heart draws nothing.
  - Variant visuals: put a datapack into the world whose `implant_patches/` file targets `anatomica_example:arm_blade` with `"variants": {"big": {"visual": {"cuboids": {"housing": {"from": [-5, 3, -5], "size": [10, 8, 10]}}}}}`. Install `cyber_arm` and `arm_blade variant big`; in third person the housing is clearly larger than without the variant.
  - Install `escape_rig`, bind `Sever Arm` and press it: the left arm disappears, drops, and you take damage.

## Gotchas

- `/anatomica install ... variant <unknown>` fails with `Unknown variant: ...`, while an item with an unknown variant installs as the base implant with a log warning. Both are intended. Commands that install need a player, so RCON cannot drive them.
- Passing GameTests are not logged by name; judge by the total and the exit code. The ERROR line `validate hook failed` belongs to an intentional test.
- A refused `anatomica:procedure` is logged at debug level only. To see why it did nothing, enable debug logging for Anatomica or run `/anatomica validate ...` with the same step.
- The GameTest server has PvP off, as a dedicated server may. Vanilla then refuses player damage whose attacker is a player, including the holder, so `anatomica:damage` on the holder names no attacker.
- The holder is at 0 health during `on_death`. `heal` has no effect there.
- `M8ProcedureGameTests` swaps the server data pack for one test body. Never call `helper.runAfterDelay` inside it, because other tests would see the swapped pack.
