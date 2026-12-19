package io.github.danielosipov.anatomica.internal.inspection;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Closes inspections automatically: tracking ends on distance, dimension change, target removal or logout; a viewer
 * that logs out or respawns (a new entity) loses all of its inspections.
 */
public final class InspectionEvents {
    private InspectionEvents() {}

    public static void onStopTracking(PlayerEvent.StopTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer) {
            InspectionServiceImpl.INSTANCE.onStopTracking(viewer, event.getTarget());
        }
    }

    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer viewer) {
            InspectionServiceImpl.INSTANCE.onViewerGone(viewer);
        }
    }

    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer viewer) {
            InspectionServiceImpl.INSTANCE.onViewerGone(viewer);
        }
    }
}
