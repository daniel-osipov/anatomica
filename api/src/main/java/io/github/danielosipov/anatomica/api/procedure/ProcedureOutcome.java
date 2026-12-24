package io.github.danielosipov.anatomica.api.procedure;

import java.util.Objects;
import java.util.Optional;
import net.minecraft.network.chat.Component;

/**
 * What became of a procedure that should run to its end at once.
 *
 * @param status whether it was applied, or what stopped it
 * @param validation the last validation result, with every warning
 * @param problem why it was not applied, to show to a player; empty only if it was
 */
public record ProcedureOutcome(Status status, ValidationResult validation, Optional<Component> problem) {
    /**
     * Validates record invariants.
     */
    public ProcedureOutcome {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(validation, "validation");
        Objects.requireNonNull(problem, "problem");
        if (problem.isPresent() == (status == Status.APPLIED)) {
            throw new IllegalArgumentException("A problem is needed unless the procedure was applied");
        }
    }

    /**
     * Returns whether the body was changed.
     *
     * @return {@code true} for {@link Status#APPLIED}
     */
    public boolean applied() {
        return status == Status.APPLIED;
    }

    /** What became of the procedure. More may be added: use a {@code default} branch. */
    public enum Status {
        /** The body was changed. */
        APPLIED,
        /** Another procedure is running on the patient. */
        BUSY,
        /** It has errors. */
        INVALID,
        /** The patient would die, which {@link WarningPolicy#REJECT_FATAL} forbids. */
        FATAL,
        /** A listener cancelled it, or it was aborted while it started. */
        CANCELLED
    }
}
