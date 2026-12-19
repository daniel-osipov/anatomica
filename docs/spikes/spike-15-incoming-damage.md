# Spike 15 — `on_incoming_damage` (scale / add / cancel / reflect) without Mixins

**Status:** **GO (Verified in GameTest)**
**Implementation:** production code directly: `EffectHookDispatcher.onIncomingDamage`, core `IncomingDamage`
**GameTests:** `m7_platingNeedsCrouchScalesAndReflects`, `m7_scaledStackingCountsCopiesOnce`; core `IncomingDamageTest`

## Key Findings (NeoForge 1.21.1, read from `_refs`)
1. `LivingIncomingDamageEvent` fires inside `LivingEntity.hurt` **before** shield blocking, the invulnerability-frame
   check and armor. Cancelling it makes `hurt` return `false`; `setAmount` changes what the rest of `hurt` sees.
2. **Invulnerability frames:** Vanilla lets a hit through while `invulnerableTime > 10` only if the source has
   `#bypasses_cooldown` or the amount exceeds `lastHurt` (only the excess is applied). Without a check, a hook would run
   for hits that never land. Therefore:
   - **results** (`cancel`, `add`, `scale`) always apply, since they shape the amount Vanilla compares;
   - **actions and reflect** run only when the hit will land (`invulnerableTime <= 10`, bypass, or amount `> lastHurt`).
     `LivingEntity.lastHurt` is made public through the access transformer (visibility only).
3. **Combining several hooks:** cancel wins → sum of `add` → product of `scale`; `reflect` fractions sum and apply to
   the **original** amount, even when the hit is cancelled (a parry).
4. **Reflect** is dealt as `damageSources().thorns(holder)` to the attacker. A static re-entrancy guard stops two
   reflecting holders from bouncing a hit back and forth.
5. Totem and `prevent_death` see the amount after scaling, because they run after `hurt` applied it.
6. **Difficulty:** `Player.hurt` scales damage from non-player living attackers by difficulty **before** the event. The
   GameTests run on `NORMAL` (factor 1).

## Production Consequences
- `on_incoming_damage` is the only hook with results. Results on other hooks are a load error.
- Every damage hook accepts a `damage_types` filter (IDs or `#tags`). The `DamageSource` and the attacker/target roles
  are available to actions.
