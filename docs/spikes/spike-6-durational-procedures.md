# Spike 6 — Durational Procedures, Auto-Abort & Totem Path

**Status:** **GO (Verified in GameTest)**
**Implementation:** `spikes/.../Spike6Procedures.java`, damage type `spikes/src/main/resources/data/anatomica_spikes/damage_type/surgical_complication.json`
**GameTests:** `spike6_totemModesThroughVanillaTotemPath`, `spike6_deathWithoutTotemAndLogoutAbortOnce`

## Key Findings (NeoForge 1.21.1)
1. **Vanilla Totem path works with a datapack damage type.** `patient.hurt(new DamageSource(registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(KEY)), Float.MAX_VALUE)` reaches `LivingEntity#checkTotemDeathProtection`. The Totem is consumed with the real effects and stats (the GameTest log shows `has reached the goal [Postmortal]`), and health ends at `1.0`. The damage type must **not** carry `bypasses_invulnerability`, because vanilla skips Totems for those sources. Use `"scaling": "never"` so Peaceful difficulty does not zero the damage.
2. **`LivingUseTotemEvent` maps all four modes.** Our source is identified with `event.getSource().is(KEY)`. Cancelling the event gives `no_effect`, and the patient then dies normally. `guaranteed_success` / `survive_only` / `custom_handling` record a pending outcome inside the listener. The procedure is resolved **after `hurt()` returns**, so nothing runs re-entrantly inside the damage call.
3. **Death auto-abort is synchronous.** Without a Totem (or with `no_effect`), `LivingDeathEvent` fires inside `hurt()`. The procedure is already aborted (`patient_died`, exactly once, unlocked once) by the time `lethalComplication` returns. A later `abort()` is a no-op.
4. **Logout auto-abort.** `PlayerEvent.PlayerLoggedOutEvent` correctly distinguishes the patient from the surgeon. Server stop is the same "abort all" call; the GameTest invokes the handler directly, because posting `ServerStoppingEvent` inside a running server would reach other mods' listeners.
5. **The body lock** rejects a second start on the same patient.

## Gotchas
- **Spawn protection swallows complications.** `ServerPlayer.spawnInvulnerableTime` is 60 ticks after join or respawn, and `hurt()` returns `false` while it is above zero for any source without `bypasses_invulnerability`. Fix: a visibility-only AT (`public net.minecraft.server.level.ServerPlayer spawnInvulnerableTime`, now in the shared `accesstransformer.cfg`), with the timer set to `0` right before the complication.
- **Invulnerable patients** (Creative/Spectator, `abilities.invulnerable`) make `hurt()` return `false`. That is a distinct outcome (`SPARED`): the patient is alive, no Totem is used, and the procedure keeps running. It must not be reported as `DIED`. This is consistent with Creative suspension (Spec 9.7).
- **Spike GameTests share one level.** Death-triggered spike listeners (the Spike 5 corpse) react to every death, so spike assertions must scope entity queries to their own position.

## Production Mapping (M2b)
- `RunningProcedure.lethalComplication()` returns `ComplicationOutcome`: `SPARED`, `DIED`, `TOTEM_SUCCESS`, `TOTEM_SURVIVED`, `TOTEM_CUSTOM`.
- The mode comes from `ProcedureEvent.Totem` (default from `model/procedure.json`).
- Damage type `anatomica:surgical_complication` with death message lang keys.

## Verified Automated Checks
- `:spikes:runGameTestServer` → **All 9 required tests passed** (twice in a row).
