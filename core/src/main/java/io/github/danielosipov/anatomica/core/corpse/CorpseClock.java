package io.github.danielosipov.anatomica.core.corpse;

/**
 * A corpse's age on {@code world_time}, advancing at its decay rate (Spec 16.2): {@code 0.0} pauses it (cooled),
 * {@code 0.1} ages ten times slower. Every rate change checkpoints, so the past is never rewritten.
 *
 * @param agedTicks age banked up to {@code lastUpdated}
 * @param decayRate the current rate
 * @param lastUpdated {@code world_time} of the last checkpoint
 */
public record CorpseClock(long agedTicks, double decayRate, long lastUpdated) {
    public CorpseClock {
        if (agedTicks < 0L) {
            throw new IllegalArgumentException("agedTicks must be >= 0");
        }
        requireValidRate(decayRate);
    }

    /** A fresh corpse at rate 1. */
    public static CorpseClock start(long now) {
        return new CorpseClock(0L, 1.0, now);
    }

    /** The age at {@code now}; a clock running backwards adds nothing. */
    public long ageAt(long now) {
        double elapsed = Math.max(0.0, (double) now - (double) lastUpdated) * decayRate;
        return agedTicks + (long) Math.floor(Math.min(elapsed, (double) (Long.MAX_VALUE - agedTicks)));
    }

    /** Checkpoints the age at {@code now} and continues at {@code rate}. */
    public CorpseClock withRate(double rate, long now) {
        requireValidRate(rate);
        return new CorpseClock(ageAt(now), rate, now);
    }

    /** Whether a lifetime of {@code maxLifetime} ticks (0 = infinite) has run out at {@code now}. */
    public boolean expired(long maxLifetime, long now) {
        return maxLifetime > 0L && ageAt(now) >= maxLifetime;
    }

    private static void requireValidRate(double rate) {
        if (!Double.isFinite(rate) || rate < 0.0) {
            throw new IllegalArgumentException("decayRate must be finite and >= 0, was " + rate);
        }
    }
}
