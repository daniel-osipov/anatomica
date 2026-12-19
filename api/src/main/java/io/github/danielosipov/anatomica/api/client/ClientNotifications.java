package io.github.danielosipov.anatomica.api.client;

import io.github.danielosipov.anatomica.api.notification.Notification;
import java.util.Objects;
import java.util.function.Consumer;
import org.jetbrains.annotations.ApiStatus;

/**
 * Shows messages in the local player's HUD, without a server.
 */
public final class ClientNotifications {
    private static volatile Consumer<Notification> sink;

    private ClientNotifications() {}

    /**
     * Shows a message. Call it on the client thread.
     *
     * @param notification the message
     * @throws IllegalStateException if Anatomica's client is not loaded
     */
    public static void show(Notification notification) {
        Objects.requireNonNull(notification, "notification");
        Consumer<Notification> current = sink;
        if (current == null) {
            throw new IllegalStateException("Anatomica's client is not loaded");
        }
        current.accept(notification);
    }

    /**
     * Registers Anatomica's HUD; called once by Anatomica's client.
     *
     * @param notificationSink receives every notification
     */
    @ApiStatus.Internal
    public static void setSink(Consumer<Notification> notificationSink) {
        sink = Objects.requireNonNull(notificationSink, "notificationSink");
    }
}
