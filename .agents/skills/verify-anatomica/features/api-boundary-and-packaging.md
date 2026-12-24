# API boundary and packaging

Verify that third-party mods can compile strictly against `anatomica-api`, that the public API passes strict Javadoc linting, and that published jars enforce exact package isolation vs. runtime bundling.

## Sub-features

- `api-only-compile` compiles `:example` with `compileOnly project(':api')` only (no access to `:core` or `:neoforge`).
- `api-javadoc` builds `:api:javadoc` with `-Xdoclint:all` and fails on any warning.
- `api-jar-isolation` (edge/negative) verifies `anatomica-api-*.jar` contains zero `internal` or `core` classes.
- `runtime-jar-bundle` verifies `anatomica-neoforge-*.jar` bundles `core`, `api`, `internal`, `data/anatomica/**`, `assets/anatomica/lang/en_us.json`, `accesstransformer.cfg`, `neoforge.mods.toml`, and placeholder assets.

## How to get to it (user POV)

- Mod authors add `compileOnly "io.github.danielosipov.anatomica:anatomica-api-1.21.1:<version>"` to their `build.gradle`, with the `ivy` repository of the mod author guide.
- Players and pack authors drop the single `anatomica-neoforge-1.21.1-*.jar` into `mods/`.

## Driving it with Gradle & zipfile

Preconditions:

- `$VERIFY_DIR` directory exists (`mkdir -p "$VERIFY_DIR"`).
- Working directory is the repository root, and `VERSION=$(sed -n 's/^mod_version=//p' gradle.properties)` is set. `build/libs/` keeps the jars of older versions, so never select a jar with a glob.

- **Build API jar, Javadoc, API-only consumer, and runtime jar.** Run `./gradlew :api:javadoc :example:compileJava :api:jar :neoforge:jar --console=plain 2>&1 | tee "$VERIFY_DIR/api-boundary-and-packaging.log"`. Expect exit code `0` and `BUILD SUCCESSFUL`.
- **Inspect `anatomica-api` jar (negative leakage check).** Run `python3 -m zipfile -l "api/build/libs/anatomica-api-1.21.1-$VERSION.jar" | tee -a "$VERIFY_DIR/api-boundary-and-packaging.log"`. Confirm only `io/github/danielosipov/anatomica/api/**` classes and `META-INF/{MANIFEST.MF,LICENSE,COPYING.LESSER,NOTICE}` appear — assert `internal/` and `core/` are absent. The M3 packages `api/effect/` (`EffectType`, `EffectContext`, `EffectTrigger`) and `api/runtime/` (`RuntimeService`, views, events) must be present (`grep -cE "api/(effect|runtime)/"` prints `35`). The packages `api/mob/` and `api/notification/` must be present. The M6 surfaces `api/inspection/` (`InspectionService`, `BodyInspection`) and `api/client/BodyWidget` (with `$Factory` and `$SelectionMode`) must be present too (`grep -cE "api/(inspection|client)/BodyWidget|api/inspection/"` prints `7`).
- **Inspect `anatomica-neoforge` jar.** Run `python3 -m zipfile -l "neoforge/build/libs/anatomica-neoforge-1.21.1-$VERSION.jar" | grep -E "danielosipov|META-INF|assets|data/anatomica" | tee -a "$VERIFY_DIR/api-boundary-and-packaging.log"`. Confirm `core/`, `api/`, `internal/`, `data/anatomica/anatomica/{body,function}/`, `data/anatomica/anatomica/deficit/`, the 14 files `data/anatomica/model/{hitbox,hopping,decay,procedure,runtime,abilities,sight,hearing,warning,power,death,skin,view,hud}.json`, `data/anatomica/tags/{entity_type/humanoid_mobs,item/attach_on_use,item/two_handed}.json`, `internal/runtime/` and `internal/client/RadialAbilityScreen`, the M6 classes `internal/inspection/`, `internal/client/gui/` (`BodyWidgetImpl`, `PickCapture`, `PickCaptureLayer`), `internal/client/hud/AnatomicaHudLayer` and `core/{picking,hud,inspection}/` (`grep -cE "internal/(client/(gui|hud)|inspection)/.+\.class|core/(picking|hud|inspection)/.+\.class"` prints at least `17`), `assets/anatomica/lang/en_us.json`, `META-INF/accesstransformer.cfg`, `META-INF/neoforge.mods.toml`, and `assets/anatomica/textures/**/*.png` are all present.

## Gotchas

- `api/build.gradle` sets `Xmaxwarns=1` and `failOnError=true`; any undocumented public record component or `@param` mismatch immediately fails `:api:javadoc`.
- `./gradlew :api:assemble :neoforge:assemble` also builds `anatomica-api-*-sources.jar`, `anatomica-api-*-javadoc.jar` and `anatomica-neoforge-*-sources.jar` (with the `core` and `api` sources). All jars carry `LICENSE`, `COPYING.LESSER` and `NOTICE`.
- Gradle's `api:jar` and `neoforge:jar` tasks must be listed explicitly; building only `:neoforge:compileJava` does not repackage `api` or `core` outputs into the runtime jar.
