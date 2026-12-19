# Spike 7 — Clocks (world_time / play_time), lazy elapsed math, owned effect cut-off

**Status:** **GO (Verified in GameTest; restart round-trip verified by code reading, re-checked live in the M3 journey)**
**Implementation:** `spikes/.../Spike7Clocks.java`
**GameTests:** `spike7_playTimeWorldTimeAndBackwardClock`, `spike7_ownedMobEffectRefreshAndRemoval`

## Key Findings (NeoForge 1.21.1)
1. **`play_time`** is `player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME))`. It is awarded once per server tick in `Player.tick()`. A `ServerPlayer` reaches that through `ServerGamePacketListenerImpl.tick() → ServerPlayer.doTick()`. GameTest mock players are **not** ticked by a connection, so tests must call `doTick()` explicitly. Five calls give exactly +5.
2. **Persistence consistency:** `PlayerList.save(ServerPlayer)` writes player data (with the attachment) and then `ServerStatsCounter.save()` in the same call. Logout and `saveAll` take the same path, so anchors stored in the attachment and the stats value never drift apart in a normal save. After a hard crash both roll back to the last autosave together.
3. **Offline:** stats belong to loaded players only. All lazy clock math runs for loaded holders, so `play_time` cannot advance while a player is offline, by design.
4. **`world_time`:** every `ServerLevel` reads `getGameTime()` through `DerivedLevelData` → overworld data, so the value is identical in every dimension. Production reads `server.overworld().getGameTime()`.
5. **Backward clocks** (a deleted stats file, an edited `level.dat`): `elapsed = max(0, now − anchor)` never yields negative progress.
6. **Owned mob effects:**
   - Night Vision flickers once `endsWithin(200)` (see `GameRenderer.getNightVisionScale`). Continuous effects must therefore be refreshed with a duration above 200; the spike uses `duration=300`, refreshed below 220.
   - A longer same-amplifier potion wins the vanilla merge, and removal never strips it.
   - A stronger own instance stacks the weaker potion as `hiddenEffect`. `removeEffect` drops the whole chain, so the hidden instance has to be re-added.
   - `MobEffectInstance.Details` is package-private. The public NBT `save()`/`load()` codec exposes `hidden_effect` without access transformers.
7. **Attribute cut-off:** `removeModifier(id)` on a transient modifier changes `getValue()` in the same tick.

## Production Consequences
- `RuntimeClocks.of(ServerPlayer)`: overworld game time plus the stats value. It replaces the per-level `ProcedureServiceImpl.clock()`.
- `model/runtime.json`: `mob_effect_duration_ticks` must be > 200, and `mob_effect_refresh_below_ticks` must be < `duration` and > 200.

## Verified Automated Checks
- `:spikes:runGameTestServer` → **All 15 required tests passed**.
