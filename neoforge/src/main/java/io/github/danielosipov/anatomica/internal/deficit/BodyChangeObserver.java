package io.github.danielosipov.anatomica.internal.deficit;

import io.github.danielosipov.anatomica.api.body.DeficitEvent;
import io.github.danielosipov.anatomica.api.body.FunctionChangeEvent;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyChange;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Fires {@link FunctionChangeEvent} and {@link DeficitEvent} once per committed change (Spec 17.2). Every commit,
 * expired disable and datapack reload ends in a holder refresh, for which {@code BodyRuntime} reports the
 * {@link BodyChange} since the player's previous refresh. The first refresh after login is a baseline.
 */
public final class BodyChangeObserver {
    private BodyChangeObserver() {}

    public static void post(LivingEntity holder, BodyChange change) {
        if (change.isEmpty()) {
            return;
        }
        Set<ResourceLocation> gained = toMc(change.gainedFunctions());
        Set<ResourceLocation> lost = toMc(change.lostFunctions());
        if (!gained.isEmpty() || !lost.isEmpty()) {
            NeoForge.EVENT_BUS.post(new FunctionChangeEvent(holder, gained, lost));
        }
        if (!(holder instanceof ServerPlayer player)) {
            return; // deficits do nothing on mobs (Spec 4.1)
        }
        toMc(change.deactivatedDeficits()).forEach(id -> NeoForge.EVENT_BUS.post(new DeficitEvent.Deactivated(player, id)));
        toMc(change.activatedDeficits()).forEach(id -> NeoForge.EVENT_BUS.post(new DeficitEvent.Activated(player, id)));
    }

    private static Set<ResourceLocation> toMc(Set<AnatomicaId> ids) {
        return ids.stream().map(IdConvert::toMc).collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
