package io.github.danielosipov.anatomica.core.procedure;

import java.util.Objects;

/**
 * Procedure tuning from {@code model/procedure.json}.
 *
 * @param vitalGraceTicks default grace length of {@code anatomica:lethal} deficit blocks without their own
 *        {@code grace_ticks} (Spec 9.7)
 */
public record ProcedureConfig(TotemMode defaultTotemMode, long vitalGraceTicks) {
    public ProcedureConfig {
        Objects.requireNonNull(defaultTotemMode, "defaultTotemMode");
        if (vitalGraceTicks <= 0L) {
            throw new IllegalArgumentException("vitalGraceTicks must be > 0");
        }
    }
}
