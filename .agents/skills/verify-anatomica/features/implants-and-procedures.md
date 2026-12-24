# Implants and procedures

Verify that Anatomica loads implant and slot-category definitions from every namespace, applies targeted `implant_patches/`, validates procedures by step-by-step simulation (slots, categories, conditions, cascades), commits them through the Procedure API, and exposes the result through `BodyView`, the library items, and the operator commands.

## Sub-features

- `implant-datapack-load` loads `anatomica/slot_category/`, `anatomica/implant/`, and `anatomica/implant_patches/` (patch files name their `target`, applied in resource-ID order), skipping each invalid implant with an error that names file and field.
- `procedure-api` validates (`ProcedureService.validate`), starts with acknowledged warnings, and completes procedures atomically; extensions cascade when their host slot or condition breaks; `Validate`/`Start`/`Complete`/`Abort` events fire.
- `conditions` evaluates built-in condition types (`and`/`or`/`not`, `part_state`, `has_implant` incl. `self`, `has_tag`, `marker`, `body_unmodified`, `origin_matches_recipient`, `function_present`) plus mod types registered in `anatomica:condition_type`.
- `items` provides `anatomica:implant` and `anatomica:body_part` items with `anatomica:implant`/`anatomica:body_part`/`anatomica:origin` components and `custom_model_data` from the definition; a definition's `item` replaces the generic item (example: `guardian_chip`, `spider_eye`), and an unknown one is reported on load; unknown implant IDs survive save/load.
- `forged-item-state` covers an implant item whose `anatomica:implant_state` holds an impossible `reached_stage` (Creative clients can send any component): it attaches, reports only real stages, and the server keeps running.
- `attach-on-use` attaches an item to its user with a right click: implants with `"attach_on_use": true` (example: `cyber_arm`, `spider_eye`), and body parts once `anatomica:body_part` is in the item tag `anatomica:attach_on_use` (empty by default). First free place, sneaking from the other end, never a replacement, fatal procedures refused. GameTests: `example_items_usingAnImplantAttachesIt`, `AttachOnUseGameTests`.
- `procedure-commands` drives `/anatomica install|remove|validate|marker|data dump` and the `Slots` line of `inspect`.
- `unknown-implant-resilience` (negative) keeps instances of unloaded implants in storage while evaluating them as absent.

## How to get to it (user POV)

- Datapack/modpack authors add `data/<ns>/anatomica/implant/*.json`, `slot_category/*.json`, `body_patches/*.json` (to add slots), and `implant_patches/*.json` (`"target": "<implant id>"`).
- Mod authors call `AnatomicaApi.procedures()` and `AnatomicaApi.items()` and register condition types with `DeferredRegister.create(AnatomicaRegistries.CONDITION_TYPE, modId)` (see `anatomica_example`).
- Operators run `/anatomica install <implant> [variant <variant>] ["<slot or part>"] [target]`, `/anatomica remove "<instance|slot|implant|part>" [target]`, `/anatomica validate install|remove ...`, `/anatomica marker add|remove <id> [part <part>] [target]`, `/anatomica data dump implant <id>|slot_category|body`. Slot addresses contain `:` and `#`, so quote them.

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository (`mkdir -p "$VERIFY_DIR"`).
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start` and `smoke_rcon.py --state-dir "$VERIFY_DIR" doctor` exited `0`.

- **Verify implant datapack load.** Run `grep "Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tee -a "$VERIFY_DIR/implants-and-procedures.log"` and expect `3 slot categories, 17 implants, 1 implant patches`, with no `Skipping implant` lines (`grep -c "Skipping implant" neoforge/run-smoke/logs/latest.log` prints `0`).
- **Dump the patched definition.** Run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/implants-and-procedures.log" "anatomica data dump implant anatomica_example:battery"` and expect the tags to include `anatomica_example:power` (added by `implant_patches/battery_power_tag.json`), `anatomica:mechanical` (added by the implant tag file) and no `target` key. Then run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/implants-and-procedures.log" "anatomica data dump slot_category"` (expect `Slot categories: anatomica_example:arm_mount, anatomica_example:torso_mount`) and `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/implants-and-procedures.log" "anatomica data dump body"` (expect `anatomica:torso[region,slots=[bay_a, bay_b]]`).
- **Command tree.** Run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/implants-and-procedures.log" "help anatomica"` and expect `/anatomica install <implant> [<slot>|variant]`, `/anatomica remove <ref> [<target>]`, `/anatomica validate (install|remove)`, `/anatomica marker (add|remove)`, and `/anatomica data dump (implant|slot_category|body|...)` next to `inspect` and `set`.
- **Negative path — no player via RCON.** Run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/implants-and-procedures.log" "anatomica install anatomica_example:battery"` and expect `A player is required to run this command here` (nothing changes).
- **Negative path — broken implant JSON is skipped, others still load.** Run:
  ```bash
  D=neoforge/run-smoke/world/datapacks/verify_broken
  mkdir -p "$D/data/verify/anatomica/implant"
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' '{"kind":"extension","slot_categories":["verify:nope"]}' > "$D/data/verify/anatomica/implant/bad.json"
  printf '%s' '{"kind":"extension","provided_slots":{"Port#1":{}}}' > "$D/data/verify/anatomica/implant/bad_slot.json"
  python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/implants-and-procedures.log" reload
  sleep 4
  grep "Skipping implant 'verify:bad\|Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tail -3 | tee -a "$VERIFY_DIR/implants-and-procedures.log"
  rm -rf "$D" && python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/implants-and-procedures.log" reload
  ```
  Expect `Skipping implant 'verify:bad': Invalid data in 'verify:anatomica/implant/bad.json' at field 'slot_categories': Unknown slot category 'verify:nope'`, then `Skipping implant 'verify:bad_slot': Invalid data in 'verify:anatomica/implant/bad_slot.json' at field 'provided_slots.Port#1': Invalid slot id 'Port#1' ...` (slot IDs must match `[a-z0-9_./-]+`; before this check a bad slot ID loaded and then crashed every body evaluation), and the `Loaded Anatomica data:` line after it still reports `17 implants`. A new folder is only discovered (and auto-enabled) by `/reload`; `datapack enable` alone answers `Unknown data pack`.
- **Forged item state, with a simulated player.** Stop the smoke server, then run `python3 -I $HOME/.claude/skills/playtest/scripts/playtest.py run implants-and-procedures/a-forged-growth-stage-does-no-harm` from the repository root. Expect `PASS` and exit code `0`. On code with the bug the server fills its whole heap, so never point this at such a build without a small `-Xmx`.
- **In-engine procedure and API GameTests.** Stop the server (`smoke_rcon.py --state-dir "$VERIFY_DIR" stop`), then run `./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/implants-and-procedures.log"`. Expect `All 154 required tests passed :)`, including `m2_procedurecommandsroundtrip` (install cyber arm + auto-slotted blade, a malformed part ID such as `"Bad Part"` is a command syntax error rather than an internal exception, `validate` changes nothing, removing the arm cascades the blade into the inventory, markers, `data dump`), `m2_unknownimplantsarepreservedandignored`, `m2_datapacksyncpayloadfitswith200implants` (logs `Datapack sync payload with 200 implants: <n> bytes`, about 235 KB, and checks that the model configs survive the JSON round trip of the client projection), `example_replacementextensionandcascadefrominventory`, `example_secondaryheartduplicatespatchesandconditions`, and `example_customconditiontypeandvalidatehook`, and `example_inventorysourcecountsitemsacrosssteps` (two identical install steps with one item in the inventory fail with `source_missing_item` at step 1 and install nothing; with two items both install and both are taken), and `example_failingsinkdoesnotleavebodylocked` (a sink that throws during `complete()` propagates its exception, but the next procedure on that patient is not rejected with `body_locked`), and `bodyitems_theownerspartsbecomeselfandnametheowneragain` (a part put back into its owner becomes their own, and names the owner again when it comes out).
- **Pure-Java engine.** Run `./gradlew :core:test --console=plain 2>&1 | tee -a "$VERIFY_DIR/implants-and-procedures.log"` (`ProcedureEngineTest`, `ConditionParserTest`, `ImplantJsonLoaderTest`, `BodyEvaluatorImplantTest`, `SlotAddressTest`). Then run `./gradlew :neoforge:test --console=plain 2>&1 | tee -a "$VERIFY_DIR/implants-and-procedures.log"`; `OriginCodecsTest` proves that an `anatomica:origin` component with an unknown `type` (from a newer Anatomica) decodes as an error instead of throwing.
- **Client-only (blocked headless).** Needs a manual `./gradlew :neoforge:runClient` check in a creative world with cheats (last passed 2026-12-07):
  - The `Anatomica` tab lists the 17 example implants, their variants and the removable body parts. Implants with an `item` show that item (`cyber_arm`, `night_lens`, `guardian_chip`, `spider_eye`); the others have a grey placeholder icon, the name `Implant` and a tooltip naming the implant ID.
  - `/anatomica install anatomica_example:cyber_arm "anatomica:right_arm"` gives a `Body Part` item for your own arm. **The arm stays rendered**: a REPLACED part is drawn, because only MISSING parts are hidden. `inspect` shows `anatomica:right_arm=replaced(repl=anatomica_example:cyber_arm)`.
  - `/anatomica install anatomica_example:arm_blade` auto-slots into the arm's `forearm` slot.
  - `/anatomica remove "anatomica:right_arm"` shows the translated warnings `⚠ Extension anatomica_example:arm_blade (...) will also be removed: host_removed` and `⚠ The body will lose anatomica:right_hand`. Only now does the arm disappear in third person, and both implants return to the inventory.
  - `attach-on-use`, in Survival: `/anatomica set anatomica:left_eye missing`, then hold two spider eyes and use them. The first becomes the left eye with a leather sound; the second is eaten if you are hungry, and `There is no free place for Spider Eye` shows above the hotbar. The hand does not play the eating animation for the first one.
  - `/give @s anatomica:implant[anatomica:implant="removed_mod:ghost_eye"]` shows the tooltip `Unknown implant: removed_mod:ghost_eye` without errors.
  - The Spike 8 `custom_model_data` override check needs `./gradlew :spikes:runClient`. In the `:neoforge` client, `anatomica_spikes:implant` is an `Unknown item`.

## Gotchas

- RCON has no player, so `install`/`remove`/`marker` without a `target` fail with `A player is required`; on an empty smoke server they cannot be driven live, which is why `m2_procedurecommandsroundtrip` runs them with an embedded `ServerPlayer`.
- Brigadier's unquoted words reject `:` and `#`, so slot addresses, part IDs, and Instance IDs in `install`/`remove` must be quoted (`"anatomica:torso#bay_a"`); suggestions already offer quoted values.
- Patches apply in sorted resource-ID order (`namespace:path`), not `/datapack` priority (Spike 8).
- Commands use a creative item source (nothing is taken) and send removed items to the target's inventory, dropping what does not fit.
- `:spikes:runGameTestServer` enables only the `anatomica_spikes` namespace (expect `All 21 required tests passed`, including the `spike7_*`/`spike9_*` clock and ability spikes). The production `anatomica` GameTests, including every `m2_*` test, need `anatomica_example` data, so they only run via `:neoforge:runGameTestServer`.
