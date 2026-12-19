package io.github.danielosipov.anatomica.internal.network;

import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import io.github.danielosipov.anatomica.internal.network.AnatomicaNetwork.SyncDatapackPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Thin NeoForge event listener forwarding player lifecycle and sync events to {@link AnatomicaRuntime}.
 */
public final class BodySyncEvents {
    private BodySyncEvents() {}

    public static void onDatapackSync(OnDatapackSyncEvent event) {
        var payload = new SyncDatapackPayload(AnatomicaRuntime.body().serverDataPack());
        event.getRelevantPlayers().forEach(player -> {
            AnatomicaNetwork.sendIfSupported(player, payload);
            if (event.getPlayer() == null) {
                AnatomicaRuntime.body().refreshAndSyncAll(player);
            }
        });
        if (event.getPlayer() == null) {
            // Corpse appearances depend on definitions too (visible implants), and they have no owner to refresh.
            // Mobs are always sent again: their hitbox may have changed, and clients resize on the packet.
            List<Entity> holders = new ArrayList<>(); // listeners of the refresh may add or remove entities
            for (ServerLevel level : event.getPlayerList().getServer().getAllLevels()) {
                level.getAllEntities().forEach(entity -> {
                    if (!(entity instanceof Player) && BodyHolders.hasBody(entity)) {
                        holders.add(entity);
                    }
                });
            }
            for (Entity holder : holders) {
                if (holder.isRemoved() || !BodyHolders.hasBody(holder)) {
                    continue;
                }
                if (holder instanceof Mob) {
                    AnatomicaRuntime.body().refreshAndSyncAll(holder);
                } else {
                    AnatomicaRuntime.body().syncAppearanceIfChanged(holder);
                }
            }
        }
    }

    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            AnatomicaRuntime.body().refreshAndSyncOwner(player);
        }
    }

    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            AnatomicaRuntime.body().refreshAndSyncAll(player);
        }
    }

    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            AnatomicaRuntime.body().refreshAndSyncOwner(player);
        }
    }

    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer watcher && BodyHolders.hasBody(event.getTarget())) {
            AnatomicaRuntime.body().onStartTracking(watcher, event.getTarget());
        }
    }

}
