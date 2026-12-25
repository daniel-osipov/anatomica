# Legless hitbox, split sync, and Storage Format v1 persistence

Verify Storage Format v1 persistence (`BodyState` / `BodyJsonCodec` / `BodyNbtCodecs` parity), strict owner vs. appearance sync privacy (`SyncOwnerBodyPayload` vs. `SyncAppearancePayload`), death/clone reset rules, and data-driven legless hitbox/locomotion modifiers.

## Sub-features

- `storage-v1-parity` serializes and deserializes `BodyState` (`format_version: 1`) identically across pure-Java `BodyJsonCodec` and Mojang DFU `BodyNbtCodecs` (`NbtOps` + `JsonOps`), preserving unknown part/implant IDs and rejecting `format_version > 1`.
- `appearance-privacy` projects only visible limbs + `legless` into `BodyAppearance` and proves `SyncAppearancePayload` wire bytes exclude internal organs (`heart`, `left_eye`), markers, and internal implants.
- `owner-sync-robustness` covers a body over 262144 characters of JSON (the server logs `Body too large to sync` and sends an empty body instead of disconnecting the player) and a body change made by a listener while another is applied (the owner gets the newer one).
- `death-clone-reset` keeps body/part markers and `anatomica:permanent`-marked missing parts across `keepInventory=false` death resets while clearing non-permanent missing parts, resources, and grace timers; known implants follow their `on_death` routing (`DeathRouter`, see deficits-death-corpse.md) and implants of unknown definitions stay.
- `legless-hitbox-scale` applies per-pose dimensions from `model/hitbox.json` multiplied by `Attributes.SCALE`, enforces `Player.setForcedPose(CROUCHING)` inside 1-block tunnels, applies transient `movement_speed` / `jump_strength` modifiers from `model/hopping.json`, and suspends them in Creative/Spectator.
- `client-rendering-and-hopping` (blocked headless) covers 3rd/1st-person missing-limb hiding, `AnatomicaArmorLayer` chestplate sleeve & leg armor hiding, legless model Y-offset (`-0.6875`), and interactive low-hop impulses (requires manual `./gradlew :neoforge:runClient`).

## How to get to it (user POV)

- Remove one or both legs via `/anatomica set left_leg missing` and `/anatomica set right_leg missing`, sneak into 1-block tunnels, switch between Survival and Creative, or test death/relog persistence.
- Mod authors query `AnatomicaApi.body(player)` (`isAppearanceOnly()`, `isUnmodified()`, `PartOrigin`).

## Driving it with Gradle & GameTestServer

Preconditions:

- `$VERIFY_DIR` directory exists (`mkdir -p "$VERIFY_DIR"`).
- Working directory is the repository root.
- No `:neoforge:runSmokeServer` is running concurrently if sharing Gradle caches/logs.

- **Run `:core` Storage v1 & evaluator TDD suite.** Run `./gradlew :core:test --rerun-tasks --console=plain 2>&1 | tee "$VERIFY_DIR/legless-hitbox-and-sync-persistence.log"`. Expect exit code `0` (`BodyStorageV1Test` + `BodyStateAndEvaluatorTest` verify Storage Format v1 compact defaults, future-version rejection, unknown-replacement-as-natural resilience, and `BodyAppearance` projection).
- **Run `:neoforge` codec parity & wire-privacy JUnit suite.** Run `./gradlew :neoforge:test --rerun-tasks --console=plain 2>&1 | tee -a "$VERIFY_DIR/legless-hitbox-and-sync-persistence.log"`. Expect exit code `0` (`BodyNbtCodecsTest` verifies `NbtOps` round-trip, `JsonOps` parity with `BodyJsonCodec`, and zero leakage of `heart` / markers / internal implants in `SyncAppearancePayload` wire bytes).
- **Run in-engine hitbox, scale, Creative suspension, and death/clone GameTests.** Run `./gradlew :neoforge:runGameTestServer --console=plain 2>&1 | tee -a "$VERIFY_DIR/legless-hitbox-and-sync-persistence.log"`. Expect `All 163 required tests passed :)`, specifically `m1_leglesshitboxforcedposeandscale` (`1.125` standing, `0.95` eye height, `< 1.0` crouch under 1-block ceiling, `1.425` scale, Creative suspension, clean restore) and `m1_deathcloneandappearanceprivacy`.
- **Negative path — a body too large to sync, with a real client.** Run `python3 -I $HOME/.claude/skills/playtest/scripts/playtest.py run legless-hitbox-and-sync-persistence/a-huge-body-does-not-disconnect` from the repository root. Expect `PASS` and exit code `0`. The nested change is covered by `BodyRuntimeTest.aCommitMadeWhileRefreshingIsTheLastStateTheOwnerGets` in the `:core` run above.
- **Negative path — unsupported future storage version & non-removable guard.** Confirmed by `BodyStorageV1Test.rejectsUnsupportedFutureFormatVersion` (`format_version: 99` throws `UnsupportedStorageVersionException`) and `BodyStateAndEvaluatorTest.rejectsRemovingNonRemovableOrUnknownParts`.
- **Blocked headless surface.** Mark `client-rendering-and-hopping` as `blocked` (`headless server has no client renderer`) unless verified live in `./gradlew :neoforge:runClient`.

## Gotchas

- Only a real client proves the size limit: simulated players receive no Anatomica packets, so nothing is encoded for them. The scenario checks the sync after attaching, not a new login; both use `BodyStreamCodecs.BODY_STATE_STREAM_CODEC`.
- `playtest.toml` lists `Body too large to sync` under `known_errors`, so no other scenario fails on that line. If it shows up in another scenario's server log, treat it as a finding.
- `EntityEvent.Size` does not override `LivingEntity.getDimensions(Pose)`, which is `final`; Vanilla ceiling clearance checks `getDimensions(Pose)` unless `Player.setForcedPose` + `Player.setPose` are updated per tick in `LeglessLocomotionHandler`.
- Dedicated server testing (`:neoforge:runSmokeServer`) also guards against client classloading leaks (`AnatomicaClient` / `ClientPayloadHandler` must only execute under `Dist.CLIENT`).
- Scenarios share the selected hotbar slot. Press the slot key before reading `SelectedItem`.
