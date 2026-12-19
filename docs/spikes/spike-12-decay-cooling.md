# Spike 12 — Decay & Cooling (Lazy Freshness)

**Status:** **GO (Verified in GameTest; freshness bar + tooltip pending client playtest)**
**Implementation:** `spikes/.../Spike12Decay.java`, `spikes/.../Spike12DecayClient.java`
**GameTests:** `spike12_freshnessCodecLazyMathAndCooling`, `spike12_lazyConversionOnContainerOpenAndInventorySweep`

## Key Findings (NeoForge 1.21.1)
1. **Component on any item.** A record component `(remaining_ticks, decay_rate, last_updated, stay_spoiled)` with `RecordCodecBuilder` + `StreamCodec.composite(VAR_LONG, FLOAT, VAR_LONG, BOOL)`, registered through `DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, …)`, survives `ItemStack.save/parse` and `ItemStack.STREAM_CODEC`. It works on vanilla items (beef, potion), so third-party items qualify too.
2. **Checkpointed lazy math.** `remainingAt(now) = max(0, remaining − floor((now − last_updated) × rate))`. `checkpoint(rate, now)` folds the elapsed decay into `remaining` before switching rate. No ticking is needed while an item sits in a chest or an unloaded chunk.
3. **Cooling = two calls.** A container that calls `setDecayRate(0)` on insert and `setDecayRate(1)` on extract pauses decay exactly: 100 ticks left after 7000 ticks inside, 60 left 40 ticks after extraction.
4. **Lazy conversion in place.**
   - `PlayerContainerEvent.Open` iterates `menu.slots` and replaces spoiled stacks via `Slot#set`.
   - A throttled `PlayerTickEvent.Post` sweeps the inventory with `Container#setItem`.
   - The count is preserved, fresh stacks are untouched, and nothing is duplicated. Server-side slot writes reach the client through the normal menu sync.
5. **`stay_spoiled`** keeps the stack, and `isSpoiled` reports it, for custom items like spoiled vials.
6. **Asset-free display.**
   - `RegisterItemDecorationsEvent#register` must be called **per item**, so the decorator iterates `BuiltInRegistries.ITEM` to cover any item that might carry the component.
   - It skips stacks that already show a durability bar.
   - The tooltip comes from `ItemTooltipEvent`, which works for every item.

## Gotchas
- Decay uses `Level#getGameTime()`, which `/time set|add` does **not** change (those set the day time), so the commands cannot fast-forward freshness.
- The client clock is `Minecraft.getInstance().level.getGameTime()`. The display is approximate between server syncs, which is fine because the server stays authoritative for conversion.
- Items that are never seen by a player (hoppers, ground items) do not convert until opened or resolved. This is accepted by Spec 12.1. Procedures and machines call `resolve()` explicitly.
- A decay `rate` must be finite and `>= 0`, and clocks that go backwards must not add freshness (`max(0, now − last)`). Production should validate both in `:core`.

## Manual Playtest Checklist (`./gradlew :spikes:runClient`)
- [ ] Hold beef, run `/anatomica_spike fresh 400` (20 s): a shrinking bar appears on the icon and the tooltip shows `Fresh: …s`.
- [ ] `/anatomica_spike cool 0` turns the bar cyan, the tooltip shows `(cooled x0.0)`, and time no longer drains it. `/anatomica_spike cool 1` resumes.
- [ ] Uncooled, the beef turns into rotten flesh about 20 s later (inventory sweep). Repeat with the beef in a chest: it converts when you open the chest. Do not use `/time add`: it changes the day time, while decay runs on game time.

## Verified Automated Checks
- `:spikes:runGameTestServer` → **All 11 required tests passed**.
