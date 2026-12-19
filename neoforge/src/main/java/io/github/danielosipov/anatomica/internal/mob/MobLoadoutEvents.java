package io.github.danielosipov.anatomica.internal.mob;

import io.github.danielosipov.anatomica.core.loadout.LoadoutRoll;
import io.github.danielosipov.anatomica.core.loadout.MobLoadoutDefinition;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import io.github.danielosipov.anatomica.internal.runtime.IdOrTag;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Rolls spawn loadouts (Spec 4.1, Spike 17). A spawn is only marked, because it may happen on a world generation
 * thread; the mob's first tick rolls. Mobs that existed before have no mark and stay as they are.
 */
public final class MobLoadoutEvents {
    private MobLoadoutEvents() {}

    /** The name of a spawn type in {@code spawn_types}. */
    public static String spawnTypeName(MobSpawnType type) {
        return type.name().toLowerCase(Locale.ROOT);
    }

    public static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        Mob mob = event.getEntity();
        String spawnType = spawnTypeName(event.getSpawnType());
        if (!mob.hasData(BodyAttachments.BODY) && !matching(mob, spawnType).isEmpty()) {
            mob.setData(BodyAttachments.PENDING_LOADOUT, spawnType);
        }
    }

    public static void onEntityTickPre(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()
                || !mob.hasData(BodyAttachments.PENDING_LOADOUT)) {
            return;
        }
        String spawnType = mob.removeData(BodyAttachments.PENDING_LOADOUT);
        MobBodyServiceImpl.INSTANCE.assign(mob,
                MobBodyServiceImpl.toApi(LoadoutRoll.roll(matching(mob, spawnType), mob.getRandom()::nextDouble)),
                Arrays.stream(MobSpawnType.values()).filter(t -> spawnTypeName(t).equals(spawnType)).findFirst());
    }

    /** A converted mob (zombie to drowned) keeps its body instead of rolling, if the new type can have one. */
    public static void onConverted(LivingConversionEvent.Post event) {
        Entity outcome = event.getOutcome();
        if (event.getEntity() instanceof Mob original && BodyHolders.isActive(original)
                && outcome instanceof Mob mob && MobBodyServiceImpl.INSTANCE.supports(mob)) {
            MobBodyServiceImpl.INSTANCE.give(mob, BodyHolders.state(original));
        }
    }

    private static List<MobLoadoutDefinition> matching(Mob mob, String spawnType) {
        if (!MobBodyServiceImpl.INSTANCE.supports(mob)) {
            return List.of();
        }
        return AnatomicaRuntime.body().serverDataPack().mobLoadouts().values().stream()
                .filter(def -> def.allowsSpawn(spawnType)
                        && IdOrTag.matches(def.entities(), mob.getType().builtInRegistryHolder(), Registries.ENTITY_TYPE))
                .toList();
    }
}
