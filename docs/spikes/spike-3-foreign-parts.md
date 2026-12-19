# Spike 3 — Foreign Body Parts Rendering

**Status:** **GO (Verified in Client Playtest — 0 Mixins)**
**Implementation:** `spikes/.../Spike3ForeignPartClient.java`, `spikes/.../SpikeSkinCache.java`

## Key Findings (NeoForge 1.21.1)
1. **Signed Profile Requirement for Mojang Skins:** `SkinManager.getInsecureSkin(GameProfile)` only downloads textures from `textures.minecraft.net` when the `GameProfile` carries signed `"textures"` properties (`new GameProfile(uuid, name)` alone falls back to `DefaultPlayerSkin`).
   - **Solution (`SpikeSkinCache`):** Asynchronously resolve profiles via `Minecraft.getInstance().getMinecraftSessionService().fetchProfile(uuid, false)` on `Util.nonCriticalIoPool()`, caching the signed `GameProfile` and passing it to `SkinManager.getInsecureSkin(...)` (retaining `DefaultPlayerSkin.get(uuid)` fallback while loading or when offline).
2. **Mixed Slim/Wide + Left/Right Support:** Baking both `ModelLayers.PLAYER` and `ModelLayers.PLAYER_SLIM` supports mixed slim/wide limbs on either arm (`left` or `right`) in both 3rd person (`ForeignArmLayer`) and 1st person (`RenderArmEvent`), including each skin's 3D outer sleeve layer (`CubeDeformation(0.25F)`).

## Verified Playtest Checks (`./gradlew :spikes:runClient`)
- [x] `jeb_` right arm (`slim`) on wide player body: verified in both 3rd person and 1st person (the thin dark cuff/cap at the hand tip matches `jeb_`'s actual `right_sleeve` `CubeDeformation(0.25F)` outer texture).
- [x] Offline/unresolvable UUID fallback renders default skin without errors or hitches.
