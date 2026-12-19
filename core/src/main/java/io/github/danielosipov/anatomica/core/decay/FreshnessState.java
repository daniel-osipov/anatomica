package io.github.danielosipov.anatomica.core.decay;

/**
 * Checkpointed, lazily evaluated freshness of an unperfused biological item (Spec 12.1).
 *
 * <p>{@code remainingTicks} is the freshness left at world time {@code lastUpdated}; from then on it drains at
 * {@code decayRate} per world tick ({@code 0} = paused, {@code 1} = normal). Nothing ticks: the current value is
 * computed on demand, and {@link #checkpoint} folds elapsed decay in before the rate changes.
 *
 * @param staySpoiled whether a spoiled item keeps its identity instead of converting to the decay result
 */
public record FreshnessState(long remainingTicks, double decayRate, long lastUpdated, boolean staySpoiled) {
    public FreshnessState {
        if (remainingTicks < 0L) {
            throw new IllegalArgumentException("remainingTicks must be >= 0, was " + remainingTicks);
        }
        requireValidRate(decayRate);
    }

    /** A fresh item decaying at the normal rate from {@code now}. */
    public static FreshnessState fresh(long ticks, long now, boolean staySpoiled) {
        return new FreshnessState(ticks, 1.0, now, staySpoiled);
    }

    /** Freshness left at world time {@code now}; a clock that went backwards counts as no elapsed time. */
    public long remainingAt(long now) {
        double elapsed = Math.max(0.0, (double) now - (double) lastUpdated);
        double decayed = elapsed * decayRate;
        if (decayed >= remainingTicks) {
            return 0L;
        }
        return remainingTicks - (long) Math.floor(decayed);
    }

    public boolean isSpoiledAt(long now) {
        return remainingAt(now) == 0L;
    }

    /** Folds decay up to {@code now} into the remaining ticks and continues at {@code rate}. */
    public FreshnessState checkpoint(double rate, long now) {
        requireValidRate(rate);
        return new FreshnessState(remainingAt(now), rate, now, staySpoiled);
    }

    private static void requireValidRate(double rate) {
        if (!Double.isFinite(rate) || rate < 0.0) {
            throw new IllegalArgumentException("decayRate must be finite and >= 0, was " + rate);
        }
    }
}
