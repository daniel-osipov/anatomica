package io.github.danielosipov.anatomica.core.implant;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Objects;
import java.util.OptionalDouble;

/**
 * Per-tick cost an implant draws from a pool to stay powered (Spec 6.2).
 *
 * @param priority when the pool runs empty, lower priorities lose power first
 * @param restartAbove fraction of the pool's max at which an unpowered implant starts again; empty uses
 *        {@code model/power.json}
 */
public record Upkeep(AnatomicaId resource, double perTick, int priority, OptionalDouble restartAbove) {
    public Upkeep {
        Objects.requireNonNull(resource, "resource");
        if (!Double.isFinite(perTick) || perTick <= 0.0) {
            throw new IllegalArgumentException("per_tick must be finite and > 0, was " + perTick);
        }
        if (restartAbove.isPresent() && !(restartAbove.getAsDouble() > 0.0 && restartAbove.getAsDouble() <= 1.0)) {
            throw new IllegalArgumentException("restart_above must be in (0, 1], was " + restartAbove.getAsDouble());
        }
    }
}
