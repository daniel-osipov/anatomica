package io.github.danielosipov.anatomica.api.procedure;

import java.util.Objects;

/**
 * Thrown when a procedure cannot start: it has errors, a warning was not acknowledged, the body is locked,
 * or a {@link ProcedureEvent.Start} listener cancelled it.
 */
public final class ProcedureRejectedException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final transient ValidationResult result;

    /**
     * Creates the exception.
     *
     * @param message human-readable reason
     * @param result the validation result at the time of rejection
     */
    public ProcedureRejectedException(String message, ValidationResult result) {
        super(message);
        this.result = Objects.requireNonNull(result, "result");
    }

    /**
     * Returns the validation result at the time of rejection.
     *
     * @return the validation result
     */
    public ValidationResult result() {
        return result;
    }
}
