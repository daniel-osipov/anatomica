package io.github.danielosipov.anatomica.internal.client;

import io.github.danielosipov.anatomica.api.notification.Notification;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.client.hud.HudNotifications;
import io.github.danielosipov.anatomica.internal.client.render.BodyLayerRegistry;
import io.github.danielosipov.anatomica.internal.inspection.InspectedBodies;
import io.github.danielosipov.anatomica.internal.inspection.InspectionPayloads;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import io.github.danielosipov.anatomica.internal.storage.OwnerResources;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Client-only payload handlers. Never loaded on dedicated servers.
 */
public final class ClientPayloadHandler {
    private ClientPayloadHandler() {}

    public static void handleDatapack(AnatomicaDataPack data) {
        AnatomicaRuntime.body().onClientReceiveDatapack(data, Minecraft.getInstance().player);
        BodyLayerRegistry.warnAboutIdleLayers(data);
    }

    public static void handleOwnerBody(int entityId, BodyState state, OwnerResources resources) {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        Entity entity = level.getEntity(entityId);
        if (entity instanceof Player player) {
            player.setData(BodyAttachments.OWNER_RESOURCES, resources);
            BodyState before = player.getData(BodyAttachments.BODY);
            AnatomicaRuntime.body().onClientReceiveOwnerBody(player, state);
            if (player == Minecraft.getInstance().player) {
                HudNotifications.onOwnerBody(player, before, state);
            }
        }
    }

    public static void handleNotification(Notification notification) {
        HudNotifications.show(notification);
    }

    public static void handleInspected(InspectionPayloads.SyncInspected payload) {
        payload.state().ifPresentOrElse(
                state -> InspectedBodies.put(payload.entityId(), new InspectedBodies.Inspected(state, payload.messages())),
                () -> InspectedBodies.remove(payload.entityId()));
    }

    public static void handleAppearance(int entityId, BodyAppearance appearance) {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        Entity entity = level.getEntity(entityId);
        if (entity != null) {
            AnatomicaRuntime.body().onClientReceiveRemoteAppearance(entity, appearance);
        }
    }
}
