package io.github.danielosipov.anatomica.api.runtime;

import java.util.Objects;

/**
 * The progress of one maturation counter.
 *
 * @param counter the counter ID within its implant
 * @param clock the clock advancing the counter
 * @param elapsedTicks elapsed ticks, capped at {@code durationTicks}
 * @param durationTicks ticks until fully matured
 * @param stage the number of stages reached
 * @param stageCount the number of stages defined
 */
public record MaturationView(String counter, ClockType clock, long elapsedTicks, long durationTicks, int stage,
        int stageCount) {
    /**
     * Validates record invariants.
     */
    public MaturationView {
        Objects.requireNonNull(counter, "counter");
        Objects.requireNonNull(clock, "clock");
    }

    /**
     * Returns whether the counter is fully matured.
     *
     * @return {@code true} once {@code elapsedTicks} reaches {@code durationTicks}
     */
    public boolean matured() {
        return elapsedTicks >= durationTicks;
    }
}
