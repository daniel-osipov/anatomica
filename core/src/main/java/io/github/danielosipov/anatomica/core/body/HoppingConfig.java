package io.github.danielosipov.anatomica.core.body;

import java.util.Objects;

/**
 * Data-driven movement, jump, and crawl configuration loaded from {@code model/hopping.json}.
 */
public record HoppingConfig(
        OneLegConfig oneLegMissing,
        BothLegsConfig bothLegsMissing
) {
    public HoppingConfig {
        Objects.requireNonNull(oneLegMissing, "oneLegMissing");
        Objects.requireNonNull(bothLegsMissing, "bothLegsMissing");
    }

    /**
     * Tuning applied when exactly one locomotion function is missing.
     */
    public record OneLegConfig(double movementSpeedMultiplier, boolean allowSprint) {}

    /**
     * Tuning applied when both locomotion functions are missing.
     */
    public record BothLegsConfig(
            double movementSpeedMultiplier,
            double jumpStrengthMultiplier,
            double hopForwardImpulse,
            boolean allowSprint
    ) {}
}
