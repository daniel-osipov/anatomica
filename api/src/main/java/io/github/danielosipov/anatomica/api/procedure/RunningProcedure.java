package io.github.danielosipov.anatomica.api.procedure;

import java.util.UUID;

/**
 * A started procedure. The body stays locked until {@link #complete()} or {@link #abort()}.
 * Anatomy only changes on completion.
 */
public interface RunningProcedure {
    /**
     * Returns the procedure being run.
     *
     * @return the procedure
     */
    Procedure procedure();

    /**
     * Returns this run's ID, unique while the server runs.
     *
     * @return the procedure ID
     */
    UUID id();

    /**
     * Reports progress (for example from a minigame) by firing {@link ProcedureEvent.Progress}. If a listener
     * cancels it, the procedure aborts with {@link ProcedureEvent.Abort.Reason#CANCELLED}.
     *
     * @param progress progress between 0 and 1
     * @return {@code true} if the procedure is still running
     * @throws IllegalStateException if the procedure is no longer active
     */
    boolean progress(float progress);

    /**
     * Applies a lethal surgical complication: fires {@link ProcedureEvent.Risk}, then deals
     * {@code anatomica:surgical_complication} damage. A held Totem of Undying behaves as decided by
     * {@link ProcedureEvent.Totem}; without one the patient dies and the procedure aborts. In
     * {@link TotemMode#GUARANTEED_SUCCESS} mode this calls {@link #complete()}, which may still abort on failed
     * re-validation.
     *
     * @return what happened
     * @throws IllegalStateException if the procedure is no longer active
     */
    ComplicationOutcome lethalComplication();

    /**
     * Returns whether the procedure has neither completed nor aborted.
     *
     * @return {@code true} while running
     */
    boolean isActive();

    /**
     * Re-validates and, if still valid, applies all steps at once, takes items from the source and sends removed
     * items to the sink. If re-validation fails, the procedure aborts and anatomy stays unchanged.
     *
     * @return the re-validation result; {@link ValidationResult#isValid()} tells whether it was applied
     * @throws IllegalStateException if the procedure is no longer active
     */
    ValidationResult complete();

    /**
     * Aborts the procedure without changing anatomy. Does nothing if it is no longer active.
     */
    void abort();
}
