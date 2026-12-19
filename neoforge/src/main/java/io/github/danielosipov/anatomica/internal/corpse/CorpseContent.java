package io.github.danielosipov.anatomica.internal.corpse;

import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers the corpse entity type. Its hitbox is the lying player model's footprint (Spike 5).
 */
public final class CorpseContent {
    private static final float WIDTH = 1.6F;
    private static final float HEIGHT = 0.35F;
    private static final int TRACKING_RANGE_CHUNKS = 10;
    private static final int UPDATE_INTERVAL_TICKS = 20;

    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, AnatomicaMod.MOD_ID);

    public static final Supplier<EntityType<CorpseEntity>> CORPSE = ENTITIES.register("corpse",
            () -> EntityType.Builder.<CorpseEntity>of(CorpseEntity::new, MobCategory.MISC)
                    .sized(WIDTH, HEIGHT)
                    .clientTrackingRange(TRACKING_RANGE_CHUNKS)
                    .updateInterval(UPDATE_INTERVAL_TICKS)
                    .fireImmune()
                    .build("corpse"));

    private CorpseContent() {}

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
    }
}
