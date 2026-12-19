# Core merge and AT runtime

Verify the pure Java `:core` domain logic (starting with composable JSON patch merging), the NeoForge visibility-only Access Transformer (`LivingEntityRenderer.layers`), and deterministic placeholder texture generation.

## Sub-features

- `composable-merge` merges recursive ID-keyed JSON objects and applies `$add`, `$remove`, `$replace` list patch ops without mutating inputs.
- `merge-null-delete` (edge/negative) removes keys mapped to `null` in patches without touching sibling keys.
- `at-visibility` verifies `LivingEntityRenderer.layers` is `public` at runtime/test time via `accesstransformer.cfg`.
- `placeholder-gen` generates the 5 asset-free PNG placeholders cleanly via Python stdlib.

## How to get to it (user POV)

- Datapack and mod authors ship `*_patches/` JSON files that modify bodies, deficits, or implants without overwriting patches from other mods.
- Client rendering layers wrap `LivingEntityRenderer.layers` with 0 Mixins.

## Driving it with Gradle & Python

Preconditions:

- `$VERIFY_DIR` directory exists (`mkdir -p "$VERIFY_DIR"`).
- Working directory is the repository root.

- **Run pure Java `:core` JUnit suite.** Run `./gradlew :core:test --rerun-tasks --console=plain 2>&1 | tee "$VERIFY_DIR/core-merge-and-at-runtime.log"`. Expect exit code `0` (`ComposableJsonMergeTest` covers multi-patch object composition, `null` key deletion, plain array replacement, `$add`/`$remove`/`$replace` deduplication, and input immutability).
- **Run `:neoforge` JUnit suite.** Run `./gradlew :neoforge:test --rerun-tasks --console=plain 2>&1 | tee -a "$VERIFY_DIR/core-merge-and-at-runtime.log"`. Expect exit code `0` (`AnatomicaModTest` asserts `LivingEntityRenderer.layers` is `public`).
- **Run placeholder generator.** Run `python3 -I scripts/generate_placeholders.py 2>&1 | tee -a "$VERIFY_DIR/core-merge-and-at-runtime.log"` and verify that `entity/{placeholder_limb,placeholder_attachment,skinless}.png` and `item/{placeholder_implant,placeholder_organ}.png` below `neoforge/src/main/resources/assets/anatomica/textures/` are non-empty PNGs. `git status --short neoforge/src/main/resources/assets` must stay empty: the output is deterministic.

## Gotchas

- `:core` must never import `net.minecraft.*` or `net.neoforged.*`; keep `core/build.gradle` restricted to Gson and JUnit 5 so domain tests always boot in ~1 s.
- ModDevGradle caches transformed Minecraft artifacts per `accesstransformer.cfg` hash; after editing `accesstransformer.cfg`, let `:neoforge:createMinecraftArtifacts` rerun before evaluating `AnatomicaModTest`.
