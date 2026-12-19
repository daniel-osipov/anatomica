# Vital parts, drowning, item round-trip, and reset

Verify the M6.1 fixes (SPEC §24):
- Deficit rules can be marked `vital`.
- A respawned body gets back the parts a vital rule needs (heart, lungs), even across `permanent` and `keepInventory`.
- `permanent` cannot be placed on a vital part.
- A player without lungs drowns on land through vanilla breathing (`anatomica:no_breathing`) instead of a grace timer.
- Removing an implant returns the exact installed item: the consumer's item type, name and components. Cooldowns, charge, maturation and hotkeys travel on it in `anatomica:implant_state`, so a remove/reinstall cannot reset a `prevent_death` cooldown.
- `/anatomica reset` restores a natural body.

## Sub-features

- `vital-flag`: `"vital": true` or any `anatomica:lethal` block makes a rule vital. Both bundled `anatomica:no_circulation` and `anatomica:no_respiration` are vital. A non-boolean `vital` is a validation error.
- `respawn-restore`: `DeathRouter` puts back the minimal set of missing parts that keeps every vital rule inactive. Markers survive, and so does a natural `permanent`. Non-vital parts such as arms stay missing with `keepInventory`. An installed extension that provides `circulation` means no restore. A kept replacement that still leaves a vital rule active (a heart with `inherit_functions: false`) is rerouted like `corpse` (falling back to `drop`), and the natural part comes back; covered by `DeathRouterTest`.
- `permanent-on-vital`: `marker add anatomica:permanent part anatomica:heart|lungs` fails with ERROR `permanent_on_vital` in any part state. `left_eye` still works.
- `fatal-warning`: a procedure that newly activates a vital rule carries a WARNING `fatal` (acknowledged by `set`).
- `no-breathing`: `{"type":"anatomica:no_breathing"}` takes an optional `damage` (> 0; absent means the vanilla drowning amount) and `respect_water_breathing` (default `true`). Air drains on land, and drowning damage starts at 0 air. Creative/Spectator and Water Breathing (when respected) stop the drain.
- `item-roundtrip`: removal returns the stored item stack, falling back to the generic `anatomica:implant` with a warning if decoding fails. A restored item that no longer names the installed implant is not returned either; the generic item of the installed implant comes back. `ItemService.implantComponent()` lets consumer item types (example: `anatomica_example:guardian_chip`) be installed. The carry keeps only cooldowns still in the future, and maturation is frozen while outside the body.
- `reset`: `/anatomica reset [<target>] [--markers]` (permission 2, one player per call) brings every part back to the patient's own natural part. It removes extensions and destroys implants without dropping them, and clears resources and grace timers. Markers are kept unless `--markers` is passed.

## How to get to it (user POV)

- Datapack authors add `"vital": true` to `data/<ns>/anatomica/deficit/*.json` and use `{"type":"anatomica:no_breathing","damage":2.0,"respect_water_breathing":false}` effect blocks.
- Mod authors register implant items with `new Item.Properties().component(AnatomicaApi.items().implantComponent(), id)`. The example mod's `ExampleImplantItems` registers `guardian_chip` this way, inside the item `RegisterEvent`.
- Players lose lungs (bubbles drain on land), die without a heart and respawn whole, and get their own named item back after a removal.
- Operators run `/anatomica reset`, `/anatomica reset --markers`, `/anatomica reset <player> [--markers]`, and `/anatomica data dump deficit`.

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository.
- The smoke server was started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start`, and `doctor` exited `0`.

Shorthand: `R() { python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/vital-drowning-item-roundtrip-reset.log" "$@"; }`

- **Vital flag and no_breathing in the dump.** Run `R 'anatomica data dump deficit' > "$VERIFY_DIR/deficit-dump.txt"`.
  - The file starts with `Deficits (15):`.
  - Isolate the lungs rule with `awk '/^anatomica:no_respiration/{f=1;print;next} f&&/^anatomica:/{f=0} f' "$VERIFY_DIR/deficit-dump.txt"`. It must contain `"vital": true` and `"type": "anatomica:no_breathing"`, and no `anatomica:lethal`.
  - The same `awk` for `anatomica:no_circulation` must show `"vital": true` and `"type": "anatomica:lethal"`.
- **Negative path: reset needs a player.**
  - `R 'anatomica reset'` → `A player is required to run this command here`.
  - `R 'anatomica reset --markers'` → the same.
  - `R 'anatomica reset @p'` and `R 'anatomica reset @p --markers'` with nobody online → `No player was found`.
  - `R 'anatomica reset @a'` → `Only one player is allowed, but the provided selector allows more than one`, because the target is a single player, like `set`.
- **Negative path: `permanent` on the heart over RCON.** `R 'anatomica marker add anatomica:permanent part anatomica:heart'` → `A player is required to run this command here`. The actual `permanent_on_vital` rejection needs a player, so it is covered by `m61_permanentonavitalpartisrejected`.
- **Negative path: an invalid `no_breathing` rule is skipped.** Run:
  ```bash
  D=neoforge/run-smoke/world/datapacks/verify_bad_breathing
  mkdir -p "$D/data/verify/anatomica/deficit"
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' '{"vital":true,"condition":{"type":"anatomica:functions_missing","functions":["anatomica:respiration"]},"effects":{"d":{"type":"anatomica:no_breathing","damage":0}}}' > "$D/data/verify/anatomica/deficit/bad.json"
  R reload; sleep 4
  grep "verify:bad\|Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tail -2 | tee -a "$VERIFY_DIR/vital-drowning-item-roundtrip-reset.log"
  rm -rf "$D" && R reload
  ```
  Expect `Skipping deficit 'verify:bad': ...` naming `effects.d.damage` and `Expected a finite number > 0, was 0`. The `Loaded Anatomica data:` line must still report `15 deficits`.
- **In-engine GameTests (player journeys).** Stop the server, then run `set -o pipefail; ./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/vital-drowning-item-roundtrip-reset.log"`. Expect `All 140 required tests passed :)` and exit code `0`. The M6.1 tests are:
  - `m61_respawnrestoresvitalpartswithandwithoutkeepinventory`: a player missing heart, lungs and left arm dies with `keepInventory` on and off. Heart and lungs come back both times, the arm only follows `keepInventory`, and no grace timer starts. A replaced heart routed `drop` is covered by `DeathRouterTest`.
  - `m61_permanentonavitalpartisrejected`: the error on heart and lungs; `left_eye` still works.
  - `m61_missinglungsdrownonland`: no lungs means no grace timer and `canBreathe` false on land. The air bar drains, and vanilla drowning damage starts at 0 air. Water Breathing and Creative both restore breathing.
  - `m61_removalreturnstheinstalleditem`: a `battery` renamed "Spare Cell" comes back with the same item and components (`isSameItemSameComponents`).
  - `m61_resetrestoresanaturalbodyanddestroysimplants`: replaced arm, extension, missing eye, marker and pool all reset, with no item drops. `--markers` removes the marker too.
  - `m61_ownitemtypekeepsitsnameandwardcooldown`: `anatomica_example:guardian_chip` installed, the save triggers, then removed and reinstalled with the cooldown still running.
  - `m61_ownerclientviewshowspools`: after an encode/decode of the datapack and owner payloads, the owner's client-side
    `BodyView` shows the `energy` pool (max 20) advanced from the server snapshot (5 → 7 after 100 ticks).
  - `m61_storeditemofanotherimplantfallsbacktotheinstalledone`: a stored item that names another implant is not returned; the generic item of the installed implant comes back.
- **Pure Java.** Run `./gradlew :core:test --console=plain` and check its exit code. The relevant classes are `VitalPartsTest`, `ImplantRoundTripTest`, `DeficitJsonLoaderTest`, `DeficitEvaluatorTest`, `DeathRouterTest`, `ProcedureEngineTest` and `BodyStorageV1Test`.
- **Client-only (blocked headless).** Manual `./gradlew :neoforge:runClient` in Survival (passed once for M6.1):
  - `/anatomica set anatomica:lungs missing` on land: the bubble bar drains steadily without flickering, then drowning damage starts. Water Breathing and Creative stop it; drowning respawns you with lungs.
  - `/anatomica set anatomica:heart missing`, wait ~10 s for the grace death and respawn: the heart is back, with no second death loop. With `keepInventory` false a corpse appears; with it true none does.
  - `/anatomica marker add anatomica:permanent part anatomica:heart` → red error `... is vital and cannot be made permanently missing`.
  - `/anatomica reset` after removing an arm and an eye and installing `cyber_arm` and `battery`: limbs render, overlay gone, no items dropped; `--markers` also removes markers.
  - `/anatomica install anatomica_example:guardian_chip`, `/damage @s 100` (the ward saves you), `/anatomica remove <ref>`, hold the returned item, `/data get entity @s SelectedItem` → `"anatomica:implant_state"` with `cooldowns`.

## Gotchas

- RCON has no player, so `reset`, `marker add` and every death or drowning journey are proved only by the `m61_*` GameTests (or a manual client). Never report them `pass` from the RCON negative paths alone.
- The deficit dump is multi-line JSON: grep by entry with `awk`, not a single-line `grep -o`.
- Passing GameTests are not logged by name. Judge by the `All 140 required tests passed` total and the Gradle exit code.
- `reset` destroys implants (discard sink) by design so that nothing is duplicated. It is not a free removal procedure.
- `BodyStreamCodecs` strips `stored_item` before network sync, so a client-side body never contains the stored stacks. Only server/`BodyJsonCodec` storage does.
- The example GameTest helpers cannot touch `spawnInvulnerableTime` (the AT applies only to `:neoforge`). The guardian chip journey therefore lives in `M61GameTests` and looks the item up via `BuiltInRegistries.ITEM`.
- `reset` takes one player (`EntityArgument.player()`), not a selector list: `@a` is a parse error. Use `@p` or a name.
- `/anatomica install` always creates a fresh generic implant item and never takes one from the inventory, so a renamed or consumer-typed item (`guardian_chip` with a name) cannot be installed by hand. That round trip is GameTest-only (`m61_ownitemtypekeepsitsnameandwardcooldown`).
- `anatomica:implant_state` is written only when there is something to carry (a running cooldown, maturation, charge or hotkeys). A freshly removed battery or an unused chip has none. F3+H shows only a component *count*; inspect with `/data get entity @s SelectedItem`.
- Deficits are suspended in Creative and Spectator: every manual journey here runs in Survival.
