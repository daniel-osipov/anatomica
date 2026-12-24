package io.github.danielosipov.anatomica.api.procedure;

import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;

/**
 * A started procedure. The body stays locked until {@link #complete()} or {@link #abort()}.
 * Anatomy only changes on completion.
 */
@ApiStatus.NonExtendable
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
     * items to the sink. If re-validation fails, the procedure aborts and anatomy stays unchanged. Warnings that are new
     * since the start do not stop it, not even fatal ones; {@link #complete(WarningPolicy)} does that.
     *
     * @return the re-validation result; {@link ValidationResult#isValid()} tells whether it was applied
     * @throws IllegalStateException if the procedure is no longer active
     */
    ValidationResult complete();

    /**
     * Validates the procedure against the body as it is now, for example to warn the surgeon before the last cut. Changes
     * nothing, and the procedure keeps running whatever the result.
     *
     * @return errors and warnings
     * @throws IllegalStateException if the procedure is no longer active
     */
    ValidationResult revalidate();

    /**
     * Like {@link #complete()}, but also aborts if {@code warnings} rejects a warning of the re-validation. The body may
     * have changed since the start, so a procedure that was harmless then can be fatal now.
     *
     * @param warnings which warnings may stand; {@link WarningPolicy#ACCEPT_ALL} if a fatal one was acknowledged
     * @return whether it was applied, or why not
     * @throws IllegalStateException if the procedure is no longer active
     */
    ProcedureOutcome complete(WarningPolicy warnings);

    /**
     * Aborts the procedure without changing anatomy. Does nothing if it is no longer active.
     */
    void abort();
}
