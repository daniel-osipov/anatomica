package io.github.danielosipov.anatomica.core.data;

/**
 * {@code model/abilities.json}: active ability input tuning (Spec 8.3).
 *
 * @param doubleSneakWindowTicks max ticks between two sneak presses that count as a double sneak
 * @param minActivationIntervalTicks server-side rate limit between activation packets of one player
 */
public record AbilityConfig(int doubleSneakWindowTicks, int minActivationIntervalTicks) {
    public AbilityConfig {
        if (doubleSneakWindowTicks <= 0 || minActivationIntervalTicks <= 0) {
            throw new IllegalArgumentException("Ability config values must be > 0");
        }
    }
}
