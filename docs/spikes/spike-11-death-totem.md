# Spike 11 — Death, Totem, and Self-Termination

**Status:** **GO (Verified in GameTest)**
**Implementation:** `spikes/.../Spike11Death.java`, damage types `anatomica_spikes:self_termination` / `vital_failure`
**GameTests:** `spike11_totemRunsBeforeDeathEventAndSavesSelfTermination`, `spike11_preventDeathCancelsAndMustRestoreHealth`, `spike11_totemRefusedInMissingHand`, `spike11_routingVisibleInCloneAndVoidDetected`, `spike11_graceTimerPersistsPausesAndRestartsAfterTotem`, `spike11_attachmentOnPlainCorpseEntityRoundTrips`

## Key Findings (NeoForge 1.21.1)
1. **Order on a lethal hit:** `LivingEntity.hurt` → `checkTotemDeathProtection` (fires `LivingUseTotemEvent` per hand) → only if no Totem was used → `die()` → `LivingDeathEvent`. A Totem save therefore never reaches `LivingDeathEvent`, so `prevent_death` (a `LivingDeathEvent` listener) runs **after** a Vanilla Totem.
2. **Cancelling `LivingDeathEvent` leaves health at 0.** The canceller must `setHealth(>0)` itself, otherwise the holder stays `isDeadOrDying`. A cancelled death never reaches LOWEST listeners that skip cancelled events, so death routing at LOWEST runs only for real deaths.
3. **Totem per hand:** `LivingUseTotemEvent#getHandHolding()` identifies the hand. Map it to an arm via `getMainArm()` (main hand) or its opposite. Cancelling the event for a missing arm makes the Totem unusable (not consumed, the `ITEM_USED` stat stays 0) and the holder dies.
4. **Self-termination:** A custom damage type **without** `bypasses_invulnerability` kills in Survival and triggers the Totem in either hand. `/kill` (`generic_kill`) and the Void (`fell_out_of_world`) bypass invulnerability, so no Totem triggers there.
5. **Spawn protection pitfall:** `ServerPlayer.spawnInvulnerableTime` (60 ticks after join and respawn) swallows non-bypassing damage. `/anatomica die` must report failure inside that window. A vital-failure timer at 0 must **retry every tick** rather than assume the kill happened.
6. **Hurt cooldown pitfall:** after a hit (including a Totem save), a second hit that is not larger than `lastHurt` within the `invulnerableTime` window is ignored. A vital failure right after a Totem is harmless, because the timer restarts at full length on a Totem save.
7. **Routing timing:** Data written onto the dying player in `LivingDeathEvent` (LOWEST) is visible on `getOriginal()` in `PlayerEvent.Clone`. Read the `keepInventory` gamerule at death time. A Void death is detected with `source.is(DamageTypes.FELL_OUT_OF_WORLD)`.
8. **Grace timers:** remaining ticks as an `Integer` attachment survive `saveWithoutId`/`load` (relog/restart). A server-side countdown in `PlayerTickEvent.Post` pauses in Creative and Spectator. A Totem saving from `vital_failure` restarts the timer through `LivingUseTotemEvent#getSource()`.
9. **Corpse holder:** A serialized attachment on a plain `Entity` (not `LivingEntity`) round-trips through entity NBT (chunk unload/reload). The production corpse can carry the body as the normal `BodyState` attachment.

## Consequences for M4
- `prevent_death`: `LivingDeathEvent` at HIGH, sets health and cancels. Routing: LOWEST, not receiving cancelled events, after the procedure auto-abort.
- `vital_failure` and `self_termination` damage types without `bypasses_invulnerability`. The grace timer stays at 0 and retries until the holder dies, or until a Totem resets it.
- The Totem is refused for a missing hand through `LivingUseTotemEvent`.

## Verified Automated Checks
- `:spikes:runGameTestServer`: **All 21 required tests passed** (6 new `spike11_*`).
