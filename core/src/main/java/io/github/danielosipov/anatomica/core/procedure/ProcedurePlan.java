package io.github.danielosipov.anatomica.core.procedure;

import java.util.List;
import java.util.Objects;

/**
 * Ordered steps of one procedure, simulated and applied together.
 */
public record ProcedurePlan(List<ProcedureStep> steps) {
    public ProcedurePlan {
        steps = List.copyOf(Objects.requireNonNull(steps, "steps"));
    }
}
