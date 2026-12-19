# Spike 2 — Missing Parts & Armor Rendering

**Status:** **GO (Verified in live client playtest, 0 Mixins + 1-line AT)**
**Implementation:** `spikes/.../Spike2MissingPartsClient.java`, `neoforge/src/main/resources/META-INF/accesstransformer.cfg`

## Key Findings (NeoForge 1.21.1)
1. **Third & First Person:** `RenderPlayerEvent.Pre`/`Post` hides arm/leg `ModelPart`s + outer layers (`leftSleeve`, `rightSleeve`, `leftPants`, `rightPants`), pushes pose `-0.6875F * scale` when legless, and restores saved visibility flags in `Post` so other players do not inherit hidden parts. `RenderArmEvent` cleanly cancels 1st-person missing arm rendering.
2. **Chestplate Sleeves (0 Mixins):** `HumanoidArmorLayer.setPartVisibility()` unconditionally sets `model.leftArm.visible = true` / `rightArm.visible = true` for `EquipmentSlot.CHEST`. Exposing `LivingEntityRenderer.layers` via `accesstransformer.cfg` lets `EntityRenderersEvent.AddLayers` replace the player renderer's `HumanoidArmorLayer` with an `ArmAwareArmorLayer` subclass overriding `setPartVisibility()`.
   - Modded armor using custom `IClientItemExtensions` models that ignore `HumanoidModel.leftArm`/`rightArm` remains best-effort (left untouched).

## Client Playtest Results
- [x] Verified in `./gradlew :spikes:runClient`: missing arms, missing chestplate sleeves (torso armor intact), missing legs + ground offset, and 1st-person hidden arm all render cleanly as expected.
