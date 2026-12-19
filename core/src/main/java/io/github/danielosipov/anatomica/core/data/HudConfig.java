package io.github.danielosipov.anatomica.core.data;

import io.github.danielosipov.anatomica.core.condition.Condition;
import java.util.Objects;
import java.util.Optional;

/**
 * {@code model/hud.json}: the owner HUD (Spec 13).
 *
 * @param visibleWhen static body condition without which the HUD shows nothing; empty always shows it
 * @param notificationTicks how long a notification stays
 * @param maxNotifications how many notifications show at once; the oldest make room
 */
public record HudConfig(Optional<Condition> visibleWhen, int notificationTicks, int maxNotifications) {
    public HudConfig {
        Objects.requireNonNull(visibleWhen, "visibleWhen");
    }
}
