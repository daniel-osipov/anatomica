# Spike 5 — Corpse Entity

**Status:** **GO (Verified in GameTest + Client Playtest)**
**Implementation:** `spikes/.../CorpseSpikeEntity.java`, `spikes/.../CorpseSpikeRenderer.java`, `spikes/.../Spike5Corpse.java`, `spikes/.../SpikeSkinCache.java`
**GameTest:** `spike5_corpseInvulnerabilityVoidAndLazyDespawn`

## Key Findings (NeoForge 1.21.1)
1. **Invulnerability & Void:** Overriding `isInvulnerableTo(DamageSource)` to return `true` (plus `fireImmune()`) keeps the corpse immune to fire, explosions, and attacks, while `LivingDeathEvent` checks `source.is(DamageTypes.FELL_OUT_OF_WORLD)` to skip spawning on Void death.
2. **Lazy Lifecycle (`world_time`):** Checking `remainingContents <= 0` and `!cooled && maxLifetime > 0 && (now - createdWorldTime) >= maxLifetime` in `evaluateLifecycle(now)` handles both chunk-loaded ticking and instant evaluation upon chunk reload without extra background tick tasks.
3. **Lying Player Model Gotchas (NeoForge 1.21.1):**
   - **`EntityModel.young` defaults to `true` (`EntityModel.java:14`)!** Vanilla's `LivingEntityRenderer` resets `model.young = living.isBaby()` on every render, whereas calling `PlayerModel.renderToBuffer(...)` directly in a custom `EntityRenderer<CorpseSpikeEntity>` leaves `young = true`, shrinking the body by 0.5× while leaving the head larger ("baby size"). Setting `model.young = false` explicitly restores true adult proportions.
   - Matching `LivingEntityRenderer`'s transform order (`translate(0, 0.235, 0)` → `YP(180 - yRot)` → `XP(+90°)` → `scale(-0.9375, -0.9375, 0.9375)` → `translate(0, -0.5, 0)`) inside a `1.6 x 0.35` hitbox lays the full-size corpse flat on its back atop the ground block, with `SpikeSkinCache` resolving the player's skin and missing limb bits hidden.

## Verified Automated Checks
- `:spikes:runGameTestServer` → `spike5_corpseInvulnerabilityVoidAndLazyDespawn`: **PASSED** (non-Void spawn + missing mask, fire/explosion/attack invulnerability, cooled pause vs. uncooled expiration, Void skip, empty contents despawn).

## Verified Playtest Checklist (`./gradlew :spikes:runClient`)
- [x] Run `/anatomica_spike arms left` then `/anatomica_spike corpse spawn` (or die in Survival): corpse renders at full adult size lying flat on its back atop the ground inside its F3+B hitbox, using player skin with left arm hidden.
