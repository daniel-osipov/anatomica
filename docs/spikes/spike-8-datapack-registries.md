# Spike 8 — Datapack Registries, Composable Patches & Implant Item Components

**Status:** **GO (Verified in GameTest; `custom_model_data` model override pending client playtest)**
**Implementation:** `spikes/.../Spike8Registries.java`, test data under `spikes/src/main/resources/data/{anatomica_spikes,spike_other}/anatomica/`
**GameTests:** `spike8_conditionRegistryAndPatchedImplants`, `spike8_implantStackUnknownIdAndCustomModelData`, `spike8_reloadReplacesImplantsLive`

## Key Findings (NeoForge 1.21.1)
1. **Custom code registry (`anatomica:condition_type`):** `new RegistryBuilder<>(KEY).sync(false).create()` stored in a static field and handed to `NewRegistryEvent#register` works. A `DeferredRegister.create(KEY, "<other_namespace>")` from a second mod registers into it without extra work. `sync(false)` is correct because condition types are evaluated server-side only.
2. **Implant data component:** `DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, modId)` plus `registerComponentType(name, b -> b.persistent(ResourceLocation.CODEC).networkSynchronized(ResourceLocation.STREAM_CODEC))`. A stack that points at an **unknown** implant ID survives both `ItemStack.save/parse` and `ItemStack.STREAM_CODEC`, so a missing content mod never breaks deserialization (Spec 14.1, 19.2). The tooltip falls back to "unknown implant".
3. **`custom_model_data`:** Setting `DataComponents.CUSTOM_MODEL_DATA` (`new CustomModelData(int)`) from the merged definition when the stack is created works. The item model selects the override through `"predicate": {"custom_model_data": N}`.
4. **Cross-namespace implants + targeted patches:** Scanning `anatomica/implant/` and `anatomica/implant_patches/` with `ResourceManager#listResources` across all namespaces, with a `"target": "<implant_id>"` field (stripped before merge) and `ComposableJsonMerge`, gives the expected result. Object keys merge, `null` removes a key, `$add`/`$remove` compose, and the later patch wins scalars.
5. **Live `/reload`:** `MinecraftServer#reloadResources(selectedIds)` re-runs the listener and fires `OnDatapackSyncEvent` (`getPlayer() == null`), so the production sync payload already hooked there pushes the new registry to every player.

## Gotchas
- **Patch order is by resource ID, not datapack priority.** `listResources` collapses each location to its top pack, and patches in different files are applied in sorted `namespace:path` order. This is deterministic but does not follow `/datapack` order. Production keeps ID order (as `body_patches/` already does) and documents it. Mapping `Resource#sourcePackId()` onto the pack order is a later option if modpacks need it.
- `Item#appendHoverText` runs on the client, so tooltip fallbacks must read the **client** registry projection, not server data.
- `DeferredRegister.createDataComponents(String)` (without a registry key) is deprecated in 21.1; use the variant that takes the key.

## Verified Automated Checks
- `:spikes:runGameTestServer` → **All 11 required tests passed** (8 existing + 3 Spike 8).
- Later (M2a): the spike run now enables only the `anatomica_spikes` namespace (7 tests). Production `anatomica` GameTests need `anatomica_example` data and run via `:neoforge:runGameTestServer`.

## Manual Playtest Checklist (`./gradlew :spikes:runClient`)
- [ ] `/give @s anatomica_spikes:implant[anatomica_spikes:implant="anatomica_spikes:cyber_arm",custom_model_data=4202]` renders the gold-ingot override; without `custom_model_data` it renders the iron ingot.
- [ ] Tooltip shows `Implant anatomica_spikes:cyber_arm`; a stack with `removed_mod:ghost_eye` shows `Unknown implant ...`.

## Out of Scope (moved)
- Skipping unknown attributes in effects → M3 (effect building blocks).
- Payload-size measurement for about 200 implants → covered by a `:neoforge` codec test in M2a (the implant projection reuses the existing `SyncDatapackPayload`).
