# Anatomica – Project Working Rules

Shared NeoForge 1.21.1 library for body modification, implants, deficits, procedures, resources, decay, and corpses.
Full specification: `docs/SPEC.md` (v0.9).

## Identifiers & Toolchain
- Mod ID: `anatomica` · Command: `/anatomica` · Data namespace: `data/anatomica/`
- NeoForge 1.21.1 (`21.1.268`), Java 21, ModDevGradle `2.0.149`, Parchment `2024.11.17`, JUnit `5.14.4`
- Package: `io.github.danielosipov.anatomica` · License: `LGPL-3.0-or-later`
- Gradle modules: `core` (pure Java, zero MC/NeoForge), `api` (`anatomica-api.jar`), `neoforge` (`anatomica.jar`), `example` (API-only `compileOnly :api`), `spikes` (disposable experiments)

## Hard Rules
1. **0 Mixins.** Use NeoForge events, Data Attachments, Attributes, Reload Listeners, and visibility-only Access Transformers (`accesstransformer.cfg`).
2. **No Magic Numbers.** All numeric tuning belongs in datapack JSON under `data/anatomica/`.
3. **No Hand-Authored Art Assets.** Placeholder textures are script-generated (`scripts/generate_placeholders.py`); lang JSON under `assets/anatomica/lang/` is allowed. Exception: the example mod (`example/`) may have its own art, with originals in `example/art`.
4. **TDD in `:core`.** Write a failing JUnit 5 test first (RED), then implement (GREEN). Inject clocks (`world_time`, `play_time`) and RNG via interfaces.
5. **API Boundary Guard.** `:example` MUST compile strictly against `:api` (`compileOnly project(':api')`). Public API changes require clean Javadoc (`:api:javadoc` with `-Xdoclint:all`).
6. **Spikes First.** Record GO/NO-GO findings for Spikes 1–13 in `docs/spikes/<name>.md` before locking production implementation.
