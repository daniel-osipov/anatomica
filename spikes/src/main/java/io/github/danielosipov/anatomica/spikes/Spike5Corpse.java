package io.github.danielosipov.anatomica.spikes;

import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Spike 5 registration and death spawn hook.
 */
public final class Spike5Corpse {
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, AnatomicaSpikesMod.MOD_ID);

    public static final Supplier<EntityType<CorpseSpikeEntity>> CORPSE_TYPE = ENTITIES.register("spike_corpse",
            () -> EntityType.Builder.of(CorpseSpikeEntity::new, MobCategory.MISC)
                    .sized(1.6F, 0.35F)
                    .clientTrackingRange(10)
                    .updateInterval(20)
                    .fireImmune()
                    .build("spike_corpse"));

    private Spike5Corpse() {}

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
    }

    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(CORPSE_TYPE.get(), CorpseSpikeRenderer::new);
    }

    public static void onPlayerDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getSource().is(DamageTypes.FELL_OUT_OF_WORLD)) {
            return;
        }
        spawnFor(player, 72000L);
    }

    public static CorpseSpikeEntity spawnFor(ServerPlayer player, long maxLifetimeTicks) {
        CorpseSpikeEntity corpse = CORPSE_TYPE.get().create(player.serverLevel());
        if (corpse == null) {
            throw new IllegalStateException("Failed to create CorpseSpikeEntity");
        }
        corpse.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
        corpse.setOwner(player.getUUID(), player.getGameProfile().getName());
        corpse.setMissingMask(SpikeState.get(player).missingPartsMask());
        corpse.setCreatedWorldTime(player.serverLevel().getGameTime());
        corpse.setMaxLifetimeTicks(maxLifetimeTicks);
        corpse.setRemainingContents(1);
        player.serverLevel().addFreshEntity(corpse);
        return corpse;
    }
}
