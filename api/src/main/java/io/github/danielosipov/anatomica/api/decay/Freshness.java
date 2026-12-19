package io.github.danielosipov.anatomica.api.decay;

/**
 * The public {@code anatomica:freshness} item component (Spec 12.1). Any item carrying it decays, including items of
 * other mods. Values are checkpoints: use {@link FreshnessApi} to read the current freshness or change the rate.
 *
 * @param remainingTicks freshness left at {@code lastUpdated}
 * @param decayRate decay per world tick: {@code 0} paused, {@code 0.1} ten times slower, {@code 1} normal
 * @param lastUpdated world game time of the last checkpoint
 * @param staySpoiled whether a spoiled item stays (marked spoiled) instead of converting to the decay result
 */
public record Freshness(long remainingTicks, double decayRate, long lastUpdated, boolean staySpoiled) {
    /**
     * Validates record invariants.
     */
    public Freshness {
        if (remainingTicks < 0L) {
            throw new IllegalArgumentException("remainingTicks must be >= 0");
        }
        if (!Double.isFinite(decayRate) || decayRate < 0.0) {
            throw new IllegalArgumentException("decayRate must be finite and >= 0");
        }
    }
}
