# Spike 4 — 0-Mixin Deficits

**Status:** **GO (Verified in GameTest + Client Playtest)**
**Implementation:** `spikes/.../Spike4Deficits.java`, `spikes/.../Spike4DeficitsClient.java`, `spikes/.../SpikeCommands.java`
**GameTests:** `spike4_mainHandAndArmlessHeadbuttAndMouthSlot`, `spike4_noDigestionPreservesGoldenAppleEffects`

## Key Findings (NeoForge 1.21.1)
1. **Server-Side Main-Hand Swap:** `Player.setMainArm(HumanoidArm)` + `ClientInformationUpdatedEvent` swaps the active hand to the remaining arm without ever mutating client `options.txt`, and restores the player's Vanilla preference cleanly.
2. **Armless (`both_hands_missing`):**
   - `ItemEntityPickupEvent.Pre` (`TriState.FALSE`) enforces Hotbar Slot 0 ("mouth slot") pickup cleanly.
   - `AttackEntityEvent` (canceled + re-entrancy-guarded `target.hurt(..., 1.0F)`) replaces held-weapon damage (verified ignoring a Diamond Sword).
   - `PlayerInteractEvent.RightClickBlock` (`setUseItem(TriState.FALSE)`) blocks held item usage while preserving empty-hand block interactions (doors, buttons, surgery stations).
3. **`no_digestion`:** Snapshotting `FoodData` before food finishes in `LivingEntityUseItemEvent.Start`/`Tick` and clamping in `Finish` yields `0` hunger and `0` saturation while keeping Golden Apple Absorption/Regeneration and potions/milk intact.
4. **Missing Eyes (Verified in playtest):**
   - 1 eye missing: black half-screen overlay via `RegisterGuiLayersEvent.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ...)` (hides on F1).
   - Both eyes missing: **full-screen solid black overlay** in the same GUI layer (no Blindness potion; chat/menus stay usable, hides on F1).
5. **Missing Ears:**
   - 1-ear `PlaySoundEvent` wrapper handles `SoundInstance` and `TickableSoundInstance` (mirroring position across look plane or centering for Mono) — verified with `/anatomica_spike sound_test`.
   - Both ears missing (**complete silence**, symmetric with full-screen black on `both_eyes_missing`): `PlaySoundEvent` sets `event.setSound(null)` for all new sounds, `ClientTickEvent.Post` calls `Minecraft.getInstance().getSoundManager().stop()` on entering deafness to silence active music/weather/loops, and `RenderGuiLayerEvent.Pre` cancels `VanillaGuiLayers.SUBTITLE_OVERLAY`.

## Verified Automated Checks
- `:spikes:runGameTestServer`:
  - `spike4_mainHandAndArmlessHeadbuttAndMouthSlot`: **PASSED**
  - `spike4_noDigestionPreservesGoldenAppleEffects`: **PASSED**

## Verified Playtest Checklist (`./gradlew :spikes:runClient` in Survival)
- [x] Eyes (`left`, `right`, `both`) and 1-ear (`left_sided`, `left_mono`) verified in playtest.
- [x] Run `/anatomica_spike ears both` + `/anatomica_spike sound_test` (and walk/place/break blocks): total silence and no subtitles confirmed.
