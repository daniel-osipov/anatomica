package io.github.danielosipov.anatomica.api.notification;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;

/**
 * Shows messages in players' HUDs from the server. Client code uses
 * {@link io.github.danielosipov.anatomica.api.client.ClientNotifications} instead.
 */
@ApiStatus.NonExtendable
public interface NotificationService {
    /**
     * Shows a message in a player's HUD. Does nothing if their client has no Anatomica.
     *
     * @param player the player who sees it
     * @param notification the message
     */
    void send(ServerPlayer player, Notification notification);
}
