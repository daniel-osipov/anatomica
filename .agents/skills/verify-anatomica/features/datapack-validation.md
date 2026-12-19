# Datapack validation

Verify what pack authors see when a datapack file is wrong. Every loader reads its JSON by the same rules: a bad value is reported once with the file and the whole field path, only that file is skipped (or, for `model/*.json`, the last good values stay), and the rest of the reload still applies.

## Sub-features

- `strict-integers`: whole numbers reject fractions instead of cutting them off.
- `null-is-absent`: an explicit `null` counts as a missing field.
- `element-paths`: an error in a list names the element, for example `stages[1]`.
- `extreme-numbers`: values that overflow or underflow are reported like any other invalid value and never abort the reload.
- `broken-files`: JSON whose root is not an object, a file called just `.json`, and a `schema_version` from a newer Anatomica are skipped.
- `recovery`: removing the pack and reloading brings back the normal counts.

Errors that belong to one kind of content (unknown slot category, forbidden effect type, broken cuboid, ...) are in the feature file of that content.

## How to get to it (user POV)

- A pack author edits files below `data/<ns>/anatomica/` or `data/anatomica/model/`, runs `/reload`, and reads the server log.

## Driving it with smoke_rcon.py & Gradle

Preconditions:

- `$VERIFY_DIR` is exported outside the repository (`mkdir -p "$VERIFY_DIR"`).
- Smoke server started cleanly via `smoke_rcon.py --state-dir "$VERIFY_DIR" start`, and `doctor` exited `0`.

- **One pack with every kind of mistake, next to a good file.** Run:
  ```bash
  LOG=neoforge/run-smoke/logs/latest.log
  D=neoforge/run-smoke/world/datapacks/verify_strict
  I=$D/data/verify/anatomica/implant
  # Reloads and waits until the new data is in the log.
  reload_and_wait() {
    local n; n=$(grep -c "Loaded Anatomica data:" $LOG)
    python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/datapack-validation.log" reload
    for _ in $(seq 150); do [ "$(grep -c "Loaded Anatomica data:" $LOG)" -gt "$n" ] && return 0; sleep .2; done
    echo "FAIL: the reload never finished"; return 1
  }
  mkdir -p "$I" "$D/data/verify/anatomica/implant_patches" "$D/data/anatomica/model"
  B='"kind":"extension","slot_categories":["anatomica_example:torso_mount"]'
  printf '%s' '{"pack":{"pack_format":48,"description":"verify"}}' > "$D/pack.mcmeta"
  printf '%s' "{$B,\"custom_model_data\":null,\"maturation\":null}" > "$I/good_null.json"
  printf '%s' "{$B,\"custom_model_data\":1.7}" > "$I/bad_fraction.json"
  printf '%s' "{$B,\"maturation\":{\"m\":{\"clock\":\"play_time\",\"duration\":100,\"stages\":[50,\"a\"]}}}" > "$I/bad_element.json"
  printf '%s' "{$B,\"schema_version\":99}" > "$I/bad_version.json"
  printf '%s' '[]' > "$I/bad_root.json"
  printf '%s' '{"target":"anatomica_example:battery"}' > "$D/data/verify/anatomica/implant_patches/.json"
  printf '%s' '{"legless":{"model_y_offset":1e300,"mob_height_factor":0.625,"poses":{"standing":{"width":0.6,"height":1.1,"eye_height":0.9}}}}' > "$D/data/anatomica/model/hitbox.json"
  printf '%s' '{"default_totem_mode":"survive_only","vital_grace_ticks":1e300}' > "$D/data/anatomica/model/procedure.json"
  START=$(wc -l < $LOG)
  reload_and_wait
  tail -n +$((START + 1)) $LOG | grep -E "verify|model/|Loaded Anatomica data:" | tee -a "$VERIFY_DIR/datapack-validation.log"
  python3 -I .agents/skills/verify-anatomica/scripts/smoke_rcon.py --state-dir "$VERIFY_DIR" cmd --evidence "$VERIFY_DIR/datapack-validation.log" "anatomica data dump procedure"
  rm -rf "$D" && reload_and_wait
  grep "Loaded Anatomica data:" $LOG | tail -1 | tee -a "$VERIFY_DIR/datapack-validation.log"
  ```
  Expect, in any order before the load line:
  - `Failed loading anatomica:model/hitbox.json; keeping fallback: ...` at field `legless.model_y_offset`: `Expected a finite number`
  - `Failed loading anatomica:model/procedure.json; keeping fallback: ...` at field `vital_grace_ticks`: `Expected positive integer, was 1e300`
  - `Invalid JSON in 'verify:anatomica/implant/bad_root.json': expected root JSON object`
  - `Skipping 'verify:anatomica/implant_patches/.json': the file needs a name, which is its ID`
  - `Skipping implant 'verify:bad_element'` at `maturation.m.stages[1]`: `Expected a finite number`
  - `Skipping implant 'verify:bad_fraction'` at `custom_model_data`: `Expected integer, was 1.7`
  - `Skipping implant 'verify:bad_version'` at `schema_version`: `Unsupported schema_version 99 (max 1)`
  - No line names `good_null`, and the load line reports `17 implants` and `1 implant patches`: the good file loaded next to the broken ones.
  - The dump still shows `ProcedureConfig[defaultTotemMode=GUARANTEED_SUCCESS, vitalGraceTicks=200]`: one bad field discards the whole model file, also its valid `survive_only`.
  - After the cleanup reload the load line reports `16 implants` again.
- **Pure Java.** `./gradlew :core:test :neoforge:test --rerun --console=plain 2>&1 | tee -a "$VERIFY_DIR/datapack-validation.log"` (use `set -o pipefail`). `JsonFieldsTest` covers the reading rules, `AnatomicaDataPackLoaderTest` and `DatapackSectionsTest` the fallback per section and the load order, `RuntimeModelConfigsTest` and `ModelConfigLoaderTest` the model files, and `ResourceManagerSourceTest` file names and IDs.

## Gotchas

- `/reload` answers `Reloading!` before the data is loaded. Wait for a new `Loaded Anatomica data:` line, as `reload_and_wait` does.
- Only the first error of a file is reported. Fix it and reload to see the next one.
- `transition_ticks` of an `anatomica:zoom` is the one known exception to `null-is-absent`: an explicit `null` is an error there.
- Vanilla codecs check `play_sound`, `spawn_particles` and predicates, so their messages look different (`No key pitch in MapLike[...]`).
