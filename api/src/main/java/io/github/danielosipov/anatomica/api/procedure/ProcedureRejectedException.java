package io.github.danielosipov.anatomica.api.procedure;

import java.util.Objects;

/**
 * Thrown when a procedure cannot start: it has errors, a warning was not acknowledged, the body is locked,
 * or a {@link ProcedureEvent.Start} listener cancelled it.
 */
public final class ProcedureRejectedException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    /** What stopped the procedure. More may be added: use a {@code default} branch. */
    public enum Reason {
        /** It has errors. */
        INVALID,
        /** A warning was not acknowledged. */
        UNACKNOWLEDGED_WARNING,
        /** Another procedure is running on the patient. */
        BUSY,
        /** A listener cancelled it, or it was aborted while it started. */
        CANCELLED
    }

    /** What stopped the procedure. */
    private final Reason reason;
    private final transient ValidationResult result;

    /**
     * Creates the exception.
     *
     * @param reason what stopped the procedure
     * @param message human-readable reason
     * @param result the validation result at the time of rejection
     */
    public ProcedureRejectedException(Reason reason, String message, ValidationResult result) {
        super(message);
        this.reason = Objects.requireNonNull(reason, "reason");
        this.result = Objects.requireNonNull(result, "result");
    }

    /**
     * Creates the exception for an invalid procedure.
     *
     * @param message human-readable reason
     * @param result the validation result at the time of rejection
     */
    public ProcedureRejectedException(String message, ValidationResult result) {
        this(Reason.INVALID, message, result);
    }

    /**
     * Returns what stopped the procedure.
     *
     * @return the reason
     */
    public Reason reason() {
        return reason;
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
