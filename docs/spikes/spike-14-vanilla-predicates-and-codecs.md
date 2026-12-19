# Spike 14 — Vanilla Predicates for `requirements`, Vanilla Codecs for Sound/Particle Actions

**Status:** **GO (Verified in GameTest)**
**Implementation:** production code directly (no `:spikes` module code): `RequirementBridge`, `VanillaActions`
**GameTests:** `m7_platingNeedsCrouchScalesAndReflects`, `spike14_requirementCost`, `example_m7_lensToggleDrainsAndShields`
(the lens loads `play_sound` through the Vanilla codec)

## Key Findings (NeoForge 1.21.1, read from `_refs`)
1. **Predicates:**
   - A string is a datapack predicate ID → `new ConditionReference(ResourceKey.create(Registries.PREDICATE, id))`.
     The reference is resolved when tested through the `LootContext` resolver, so reload order between Anatomica data
     and `data/<ns>/predicate/` does not matter.
   - An object is an inline condition → `LootItemCondition.DIRECT_CODEC` with
     `RegistryOps.create(JsonOps.INSTANCE, registries)`.
   - The registries come from `AddReloadListenerEvent.getRegistryAccess()`. The reload listener receives them in its
     constructor.
2. **LootContext:** a custom `LootContextParamSet`: `THIS_ENTITY` and `ORIGIN` required; `DAMAGE_SOURCE`,
   `ATTACKING_ENTITY` and `DIRECT_ATTACKING_ENTITY` optional (filled in damage hooks). The resolver is
   `server.reloadableRegistries().lookup()`. A predicate that throws counts as failed and is logged once.
3. **Sound/particles:** `EnchantmentEntityEffect.apply(ServerLevel, int level, EnchantedItemInUse, Entity, Vec3)` reads
   only `item.owner()`. Therefore `new EnchantedItemInUse(ItemStack.EMPTY, null, holder, item -> {})` works, and
   `PlaySoundEffect.CODEC` / `SpawnParticlesEffect.CODEC` decode the same JSON shapes as enchantments. The level is the
   copy count. Unknown fields (`type`, `target`) are ignored by the map codecs.
4. **Cost (GameTest server, one crouch predicate):** about **1.5 µs** per requirement check, including the
   LootContext build. A plan rebuild with requirements costs about **20–24 µs**. Continuous requirements are re-checked
   once per runtime poll (`poll_interval_ticks`), and hook requirements only when the hook fires.

## Production Consequences
- `requirements` is accepted on every effect block except `provides_function` (a function must not depend on world
  state). Requirements are stripped from client projections; the client never evaluates them.
- `play_sound` and `spawn_particles` are registered by the platform, not by `:core`. Clients parse them as opaque.
- No caching layer is needed for requirements at the measured cost.
