# Skin and concealment: removable skin, skinless look, `conceal`

Verify M9a: the **skin** can be removed and provides `anatomica:integument`; without it the deficit **`no_skin`** scales incoming damage (`anatomica:damage_taken`, defaults in `model/skin.json`) and the body shows **muscle**; **`anatomica:conceal`** hides implants, limbs and the skinless look from other players, filtered on the server. Example content: `anatomica_example:synthskin`, `holo_sleeve`.

## Sub-features

- `m9a-datapack-load` loads 17 implants, 12 functions, 15 deficits and `model/skin.json`. Broken `conceal` and `damage_taken` blocks are skipped with an error that names the file and field.
- `removable-skin` covers removal as an item, re-attaching it, and a replacement skin that keeps `integument`. Missing skin is not lethal.
- `skinless-damage` covers double damage, the exception `#minecraft:bypasses_armor`, and suspension in Creative.
- `conceal-filter` covers the packet a second player receives: natural limb instead of a missing or replaced one, no visible implants, `skinless` false. The server's own appearance stays real.
- `conceal-resend` covers a toggle (sent at once), a requirement that flips (sent at the next poll), and no packet when nothing changed.
- `skinless-corpse` covers the appearance of a corpse, with and without concealment.

## How to get to it (user POV)

- Datapack authors use `anatomica:conceal` and patch `no_skin` or `model/skin.json` (see `docs/guides/getting-started-datapacks.md`).
- Mod authors read `BodyView.isSkinless()`, `Functions.INTEGUMENT` and `Deficits.NO_SKIN`.
- Operators run `/anatomica set anatomica:skin missing` and `/anatomica data dump skin`.
- Players install `holo_sleeve` in a torso bay and switch on `Holo Sleeve`.

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository (`mkdir -p "$VERIFY_DIR"`).
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start`, and `doctor` exited `0`.

- **Verify data load.** Run `grep "Loaded Anatomica data:\|Skipping" neoforge/run-smoke/logs/latest.log | tee -a "$VERIFY_DIR/skin-and-concealment.log"`. Expect `12 functions`, `17 implants`, `15 deficits` and no `Skipping` line for `anatomica` or `anatomica_example`, except the optional `combat_overhaul` attribute.
- **Dump the tuning.** Run `python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/skin-and-concealment.log" "anatomica data dump skin"`. Expect `Skin: SkinConfig[damageScale=2.0, damageTypes=[], exceptDamageTypes=[#minecraft:bypasses_armor]]`.
- **Negative path: broken blocks are skipped.** Run:
  ```bash
  R=.agents/skills/verify-anatomica/scripts/smoke_rcon.py
  D=neoforge/run-smoke/world/datapacks/verify_broken_m9a
  I=$D/data/verify/anatomica/implant
  mkdir -p "$I" "$D/data/verify/anatomica/deficit"
  B='"kind":"extension","slot_categories":["anatomica_example:torso_mount"]'
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' "{$B,\"effects\":{\"c\":{\"type\":\"anatomica:conceal\"}}}" > "$I/empty_conceal.json"
  printf '%s' "{$B,\"effects\":{\"c\":{\"type\":\"anatomica:conceal\",\"parts\":[\"anatomica:skin\"],\"show_as\":\"gone\"}}}" > "$I/bad_show_as.json"
  printf '%s' '{"condition":{"type":"anatomica:functions_missing","functions":["anatomica:integument"]},"effects":{"d":{"type":"anatomica:damage_taken","scale":-1}}}' > "$D/data/verify/anatomica/deficit/bad_scale.json"
  python3 -I $R --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/skin-and-concealment.log" reload
  sleep 5
  grep "verify:\|Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tail -4 | tee -a "$VERIFY_DIR/skin-and-concealment.log"
  rm -rf "$D" && python3 -I $R --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/skin-and-concealment.log" reload
  ```
  Expect:
  - `Skipping implant 'verify:empty_conceal'` at `effects.c`: `conceal needs "implants" or "parts"`
  - `Skipping implant 'verify:bad_show_as'` at `effects.c.show_as`: `Expected "natural" or "hidden"`
  - `Skipping deficit 'verify:bad_scale'` at `effects.d.scale`: `Expected a finite number >= 0, was -1`
  - The `Loaded Anatomica data:` line still reports `17 implants` and `15 deficits`.
- **In-engine GameTests.** Stop the server, then run `set -o pipefail; ./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/skin-and-concealment.log"`. Expect `All 163 required tests passed :)` and exit code `0`. The M9a tests live in `M9GameTests`. Its watcher is a player in the level whose connection records every `SyncAppearancePayload`.
- **Pure Java.** `set -o pipefail; ./gradlew :core:test :neoforge:test --rerun --console=plain 2>&1 | tee -a "$VERIFY_DIR/skin-and-concealment.log"`. Covers `ConcealmentTest` (implants, parts, `hidden`, legs, skin), the concealment cases in `BodyRuntimeTest`, `EffectPlanM7Test` and `EffectParserM7Test`, `damage_taken` in the deficit tests, and the appearance codec.
- **Client.** `bot_view.py` in [player-life-with-bots.md](./player-life-with-bots.md) shows skinless players, a skinless spectator and `holo_sleeve` to a real client. First person, armor and capes need a manual client; the checklist is in `docs/spikes/spike-18-skinless-concealment.md`.

## Gotchas

- `minecraft:generic`, fall, fire ticks (`on_fire`) and magic are in `#minecraft:bypasses_armor`, so they are **not** doubled. Test with a cactus or a mob hit.
- `SyncAppearancePayload` goes only to players who track the chunk. A mock watcher needs `level.addNewPlayer` **and** `chunkSender.sendNextChunks`, otherwise it receives nothing.
- The owner always sees the real body, so one client alone cannot check concealment.
- `holo_sleeve` fails while the wearer sprints. That is the example's `requirements`, not a bug.
- `/anatomica inspect` and inspection sessions show the real body on purpose.
