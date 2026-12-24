# Deficits, death, and corpse

Verify that Anatomica derives deficits from data-driven rules (`anatomica/deficit/` + `deficit_patches/`, `priority`/`replaces`), enforces them server-side without Mixins (locked slots, main-arm swap, two-handed items, armless headbutt and mouth slot, no digestion) except in Creative/Spectator, kills through independent vital grace timers (`anatomica:vital_failure`, Totem restarts them), routes implants on death (`on_death`, `ImplantDeathEvent`, `prevent_death`), spawns the invulnerable `anatomica:corpse` holder that ages and can be harvested, and exposes `die`, `corpse clear`, and `data dump deficit|corpse`.

## Sub-features

- `deficit-datapack-load` loads 15 bundled rules plus `deficit_patches/` (example `limp.json` merges into `anatomica:one_leg_missing`); an invalid rule is skipped with an error naming file and field; conditions may only use static built-in types.
- `deficit-rules` evaluates rules with `replaces` (both eyes → only `both_eyes_missing`) and fires `DeficitEvent.Activated/Deactivated` + `FunctionChangeEvent` once per committed change.
- `enforcement` locks the offhand (one hand) and legs/feet (legless), ejecting into the inventory or dropping when full; swaps the main arm (client opt-out `auto_main_arm`); blocks `#anatomica:two_handed` items one-handed; armless blocks item use, headbutts for the rule's flat damage, and picks up into the mouth slot only; no digestion keeps food effects but not nutrition, refuses cakes, and blocks the Saturation effect.
- `covered-sight`: `anatomica:cover_sight` (example `blinder`, slots `anatomica:head#left_brow` and `#right_brow`) darkens its half of the screen without a deficit, also in Creative. Two darken everything, and then Endermen ignore the look, as with two missing eyes (GameTests `example_sight_*`; the screen needs a client).
- `suspension` in Creative/Spectator removes enforcement and deficit modifiers while `activeDeficits` stays truthful.
- `vital-flag`: rules marked `"vital": true` (or carrying a `lethal` block) are vital; the bundled `no_circulation` (lethal grace timer) and `no_respiration` (`anatomica:no_breathing`, drowning; see `vital-drowning-item-roundtrip-reset.md`) are both vital.
- `grace-timers` (for `lethal` rules such as `no_circulation`; lungs drown instead since M6.1) start at `model/procedure.json` `vital_grace_ticks`, count down online only, kill with `vital_failure` (retrying through spawn protection), and restart after a Totem or `prevent_death` save.
- `death-routing` applies implant `on_death` (default keep/corpse; drop chances and `keep_implants` are in `power-items-surgery.md`), drops nothing in the Void, puts natural parts into the corpse only, and supports partial drops (example: ripe `heart_seed`).
- `corpse` is invulnerable, ages lifetime and contents on one clock (rate 0 pauses), hands loose items to an interacting player, despawns when empty or expired, and is a procedure patient whose outputs keep the remaining freshness.
- `commands`: `die` (permission 0, server config `allow_self_termination`), `corpse clear [<targets>|radius <r>]`, `data dump deficit|corpse|death`, and the extended `inspect` lines (`{on_death keep/corpse@0.5}` shows a chance below 1, `, mob drop@0.1` a different route on mobs).

## How to get to it (user POV)

- Datapack authors add `data/<ns>/anatomica/deficit/*.json`, targeted `deficit_patches/*.json` (`"target": "<rule id>"`), an implant `on_death` object, `prevent_death` blocks, and `data/<ns>/anatomica/corpse.json` (`"enabled": true`; `anatomica_example` enables corpses).
- Mod authors listen to `DeficitEvent`, `FunctionChangeEvent`, and `ImplantDeathEvent`, and use `AnatomicaApi.corpses()` (`find`, `setDecayRate`, `discard`).
- Players lose parts via procedures (or operators via `/anatomica set <part> missing <player>`), see the black screen halves, muffled audio, and the "Vital failure in N s" action bar, and may run `/anatomica die`.
- Operators run `/anatomica corpse clear`, `/anatomica data dump deficit|corpse`, and edit `serverconfig/anatomica-server.toml`.

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$RUN_ID` and `$VERIFY_DIR` are exported outside the repository (`mkdir -p "$VERIFY_DIR"`).
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start`, and `doctor` exited `0`.

Shorthand below: `R='python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/deficits-death-corpse.log"'` (run each `$R '<command>'` via `eval`, or spell the command out).

- **Verify data load.** `grep "Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tee -a "$VERIFY_DIR/deficits-death-corpse.log"` ends with `15 deficits, 1 mob loadouts, corpses enabled`.
- **Dumps.** `anatomica data dump corpse` → `Corpse: CorpseConfig[enabled=true, maxLifetimeTicks=72000]`. `anatomica data dump deficit` starts with `Deficits (15):`, and the `anatomica:one_leg_missing` entry contains the `"limp"` effect from the example patch. The dump is multi-line JSON, so a single-line `grep -o` misses it; isolate the entry with `... cmd 'anatomica data dump deficit' | awk '/^anatomica:one_leg_missing/{f=1} f&&/^anatomica:/&&!/one_leg/{f=0} f' | grep '"limp"'`.
- **Corpse clear.** `summon anatomica:corpse 0 -60 0` twice (each answers `Summoned new Corpse`), then `execute positioned 0 -60 0 run anatomica corpse clear radius 5` → `Removed 2 corpses`; a second `anatomica corpse clear` → `Removed 0 corpses`.
- **Negative path — `die` needs a player.** `anatomica die` → `A player is required to run this command here`.
- **Negative path — broken deficit JSON is skipped.** Run:
  ```bash
  D=neoforge/run-smoke/world/datapacks/verify_broken_deficit
  mkdir -p "$D/data/verify/anatomica/deficit"
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' '{"condition":{"type":"anatomica:functions_missing","functions":["anatomica:left_sight"]},"effects":{"f":{"type":"anatomica:provides_function","function":"anatomica:circulation"}}}' > "$D/data/verify/anatomica/deficit/bad.json"
  python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/deficits-death-corpse.log" reload
  sleep 4
  grep "verify:bad\|Loaded Anatomica data:" neoforge/run-smoke/logs/latest.log | tail -2 | tee -a "$VERIFY_DIR/deficits-death-corpse.log"
  rm -rf "$D" && python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/deficits-death-corpse.log" reload
  ```
  Expect `Skipping deficit 'verify:bad': ...` naming `effects.f.type` and `is not allowed in deficit rules`, and the `Loaded Anatomica data:` line still reports `15 deficits`.
- **In-engine GameTests (player journeys).** Stop the server, then run `./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/deficits-death-corpse.log"`. Expect `All 160 required tests passed :)`, including:
  - `m4_replacessuppressestheoneeyerules`, `m4_lockedslotsejectintoinventoryordrop` (full inventory drops), `m4_mainarmswapsandrestores` (offhand shield ejected, opt-out, restore), `m4_twohandeditemsarmlessheadbuttandmouthslot`, `m4_nodigestionkeepsfoodeffects`, `m4_creativesuspendsenforcementbutnottherules`.
  - `m4_gracetimerkillsandtotemrestartsit`, `m4_preventdeathsavesoncethencoolsdown`, `m4_deathroutesimplantsintocorpseanddestroysvolatile`, `m4_voiddeathleavesnocorpse`.
  - `m4_corpseisinvulnerableagesandharvestswithremainingfreshness`, `m4_diecommandtotemandserverconfig` (Totem triggers; disabled by config), `m4_corpseclearremovescorpsesinradius`.
  - `bodyitems_partsagewiththecorpseduringalongsurgery`: a part taken from a corpse also ages while the surgery runs.
  - `example_m4_bodyeventsfireonceperchange`, `example_m4_ripeheartseeddropsintothecorpse`.
- **Pure Java.** `./gradlew :core:test --console=plain` (`DeficitJsonLoaderTest`, `DeficitEvaluatorTest`, `GraceTimersTest`, `DeathRouterTest`, `DeathPreventionTest`, `CorpseTest`, `DeficitModelConfigsTest`).
- **Client-only (blocked headless).** Manual `./gradlew :neoforge:runClient` (with the example mod; not yet run for M4):
  - `/anatomica set left_eye missing` → left half black; add `right_eye` → whole screen black; F1 hides the overlay.
  - Ears: one missing → sounds mirrored (client config `hearing_mode` ONE_SIDED) or straight ahead (MONO); both → silence and no subtitles.
  - `/anatomica set heart missing` → action bar "Vital failure in N s" + the whole screen pulses red (`grace_vignette`); death message "… body gave out"; relog mid-countdown keeps the remaining time.
  - Right arm missing → main arm flips left and back when restored; toggling `auto_main_arm` off keeps the Vanilla choice.
  - Both arms missing: doors open, items cannot be used, a sword hit deals 1 damage.
  - `/gamerule keepInventory false` + death → corpse with the player's skin and missing limbs; `/anatomica corpse clear` removes it.
  - Negative path: `/gamerule keepInventory true` + death with nothing routed to the corpse → **no** corpse (an empty corpse is never spawned).
  - Creative mode removes all of the above effects.
- **Playtest scenarios.** From the repository root, run `python3 -I $HOME/.claude/skills/playtest/scripts/playtest.py run deficits-death-corpse`. They cover the darkness, warnings, lost hands, hearts and ears, `auto_main_arm`, `grace_vignette`, F1 and third person. Look at every picture.

## Gotchas

- No corpse after a `keepInventory` death is correct: natural parts and kept implants stay with the player, so the corpse
  would be empty and is not spawned (`DeathEvents`: corpse only with contents or partial drops). Corpses are off in the
  library and switched on by the example mod's `corpse.json`.
- A `permanent` marker on a present part only marks it; it does not remove it. Test the eye overlay with
  `/anatomica set anatomica:left_eye missing`, and leave the eye missing a few seconds before judging the overlay.

- RCON has no player: `set`, `inspect`, `die` and every death journey run only in the GameTests (or a manual client). Do not report them as `pass` from RCON.
- `anatomica_example` enables corpses for the whole server (`corpse.json` is OR-merged); the library alone ships `enabled: false`, covered by `CorpseTest`.
- Mock GameTest players never log in, so the first commit only records the event baseline (`example_m4_bodyeventsfireonceperchange` commits a marker first).
- Spawn protection (`spawnInvulnerableTime`, 60 ticks after join/respawn) swallows `vital_failure`/`self_termination`; tests zero it, and `die` reports failure inside it.
- `ServerPlayer#clientInformation()` reflects the swapped arm, not the client's choice; the preference is recorded at login and on options updates.
- `corpse clear` without arguments clears every loaded corpse in every dimension; use `radius` near other tests or players.
- A dead player is saved dead, and procedures on the dead are refused (`Procedure blocked (1 errors)`). A scenario that kills a bot must respawn it, or later scenarios fail.
