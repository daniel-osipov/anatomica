# Spike 1 — Legless Player Vertical Slice

**Status:** **GO (Verified in GameTest + Client Playtest)**
**Implementation:** `spikes/.../Spike1Legless.java` · **GameTest:** `SpikeGameTests.spike1_leglessHitboxAndScale`

## Key Findings (NeoForge 1.21.1)
1. **`EntityEvent.Size` vs. `LivingEntity.getDimensions(Pose)`:** `LivingEntity.getDimensions(Pose)` is `final` and ignores `EntityEvent.Size`. `Entity.refreshDimensions()` fires `EntityEvent.Size` and updates `player.getBbHeight()`, `player.getEyeHeight()`, and `player.getBoundingBox()`.
2. **1-Block & 1.5-Block Clearance (`Player.setForcedPose`):**
   - Vanilla's `Player.updatePlayerPose()` checks ceiling clearance via `getDimensions(Pose)` (`1.8` standing, `1.5` crouching), NOT `EntityEvent.Size`.
   - **0-Mixin solution:** Calling `player.setForcedPose(chosen)` + `player.setPose(chosen)` on both server and client in `PlayerTickEvent.Pre` checks `player.level().noCollision(...)` using the legless pose dimensions: standing (`1.125`) fits under 1.5-block overhangs automatically, pressing Shift crouches to `0.88` to enter 1-block tunnels, and `setForcedPose(CROUCHING)` keeps the player crouched automatically while under a 1-block ceiling until clear headroom returns.
   - Lookahead auto-crouch was tested and intentionally removed per playtest feedback — manual Shift entry feels cleaner and avoids unwanted crouches.
3. **Scale Compatibility:** Multiplying legless dimensions by `Attributes.SCALE` (`1.425`) works cleanly (`1.603` standing height).

## Verified Automated & Playtest Checks
- `:spikes:runGameTestServer` → `spike1_leglessHitboxAndScale`: **PASSED** (`bbHeight=1.125`, `eyeHeight=0.95`, `CROUCHING < 1.0`, `setForcedPose(CROUCHING)` inside 1-block gap, `scale=1.425` → `1.603`, transient speed/jump modifiers added and removed on reset).
- Client playtest verified: standing under 1.5-block overhang, manual Shift crouch into 1-block tunnels + auto-crouch retention underneath, crawling speed, low hop impulses, and scaling.
