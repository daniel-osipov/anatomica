# Helpers for consumer mods

Verify what 0.2.0 and 0.3.0 added so that a mod needs no workaround of its own: find where an item fits, attach and detach by address, learn which functions a procedure would take, give an implant its own item, and route implants of mobs apart from those of players.

## Sub-features

- `places-and-addresses` covers `ItemService.places(body, stack)`, `BodyView.isFree(address)`, `ProcedureStep.attach` and `detach`: parts, part slots and slots on an installed implant with the same calls. A natural part, an unknown slot and an item that fits nowhere are never offered as free.
- `lost-functions` covers `ValidationResult.lostFunctions()`: the final body counts, so removing an arm and installing a cyber arm in one procedure loses nothing.
- `own-item` covers the implant field `item`: `createImplant`, the creative tab and mob loot use it. An unknown item is reported and falls back to `anatomica:implant`.
- `mob-routing` covers `on_death.mob`: `destroy` keeps an implant out of mob loot. Without it, `no_keep_inventory` decides.
- `perform` covers `ProcedureService.perform` and `onSelf`, `RunningProcedure.revalidate` and `complete(WarningPolicy)`: a refusal has a status and a text, changes nothing and does not throw, and a procedure that became fatal stops. GameTests `perform_*`.
- `eject` covers `"slot": "self"`: an implant takes itself out of either bay, and its cooldown goes along. GameTest `perform_anImplantTakesItselfOutOfAnySlot`.
- `side` covers `BodyPartRenderContext.side()` and `render(...)`. The side is tested in `ImplantSideTest`; how it looks needs a client.
- `own-ability-key` covers `RegisterAbilityKeysEvent` and the release of a held ability. The scenario `a_mods_key_holds_an_ability` in `scenarios/new_in_0_2.py` proves it with a real key.

## How to get to it (user POV)

- Mod authors call `AnatomicaApi.items()`, `AnatomicaApi.procedures()` and `AnatomicaApi.body(entity)` (guide: `docs/guides/getting-started-mod-authors.md`).
- Datapack authors set `item` and `on_death.mob` in `data/<ns>/anatomica/implant/*.json`.
- Players see the result: a killed mob drops the mod's own item, or nothing.

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$VERIFY_DIR` is exported outside the repository.
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start`, and `doctor` exited `0`.

- **Loot of a mob with three kinds of implants, one of them with a broken `item`.** Run:
  ```bash
  rc() { python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/consumer-mod-helpers.log" "$1"; }
  D=neoforge/run-smoke/world/datapacks/verify_helpers
  I=$D/data/verify/anatomica/implant
  L=$D/data/verify/anatomica/mob_loadout
  mkdir -p "$I" "$L"
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' '{"kind":"extension","slot_categories":["anatomica_example:torso_mount"],"item":"minecraft:clock"}' > "$I/own_item.json"
  printf '%s' '{"kind":"extension","slot_categories":["anatomica_example:torso_mount"],"item":"minecraft:compass","on_death":{"mob":"destroy"}}' > "$I/lost.json"
  printf '%s' '{"kind":"extension","slot_categories":["anatomica_example:torso_mount"],"item":"verify:nope"}' > "$I/typo.json"
  printf '%s' '{"entities":"minecraft:zombie","chance":0,"sets":[{"implants":[{"id":"verify:own_item"},{"id":"verify:lost"}]}]}' > "$L/two.json"
  printf '%s' '{"entities":"minecraft:zombie","chance":0,"sets":[{"implants":[{"id":"verify:typo"}]}]}' > "$L/broken.json"
  rc reload
  sleep 5
  grep "verify:typo\|Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tail -2 | tee -a "$VERIFY_DIR/consumer-mod-helpers.log"
  for set in two broken; do
    rc 'summon minecraft:zombie 0 200 0 {NoAI:1b,NoGravity:1b,PersistenceRequired:1b,Tags:["hm"]}'
    sleep 1
    rc "anatomica mob assign @e[tag=hm] verify:$set"
    rc 'anatomica inspect @e[tag=hm,limit=1]'
    rc 'kill @e[tag=hm]'
    sleep 1
    rc 'execute as @e[type=item] run data get entity @s Item'
    rc 'kill @e[type=item]'
  done
  rm -rf "$D" && rc reload
  ```
  Expect:
  - A warning `Implant 'verify:typo' names unknown item 'verify:nope'`, and `20 implants` in the load line: the implant itself still loads.
  - `two`: `inspect` lists `verify:own_item` and `verify:lost`. The items include a `minecraft:clock` with the component `"anatomica:implant": "verify:own_item"` and **no** `minecraft:compass`.
  - `broken`: the items include an `anatomica:implant` with `"anatomica:implant": "verify:typo"`.
- **In-engine GameTests (API only).** Stop the server, then run `set -o pipefail; ./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/consumer-mod-helpers.log"`. Expect `All 160 required tests passed :)` and exit code `0`. The tests are `example_items_placesAreWhereAnItemFits`, `example_items_validationNamesLostFunctions` and `example_items_anImplantComesAsItsOwnItem`, and `m10_implantsJoinTheLoot` for `on_death.mob`.
- **Own ability key.** `$PT run hud-radial-zoom` (see `SKILL.md`), or `blocked` without a display.

## Gotchas

- Zombies also drop rotten flesh and rare loot. Judge only the named items.
- A torso has two bays, so a third extension of a loadout is left out without an error. That is why the broken implant has its own loadout.
- `places` includes taken addresses. Only `isFree` or `validate` tells whether something can go there now.
- `chance` is `0` in both loadouts, so no other zombie rolls them. `mob assign` ignores `chance`.
