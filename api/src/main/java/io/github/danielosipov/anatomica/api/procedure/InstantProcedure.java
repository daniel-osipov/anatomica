package io.github.danielosipov.anatomica.api.procedure;

import java.util.Collection;
import org.jetbrains.annotations.ApiStatus;

/**
 * A validated procedure that starts and completes in one call. Nothing changes before {@link #apply()}. Warnings must
 * be acknowledged first, so code never causes a fatal change by accident.
 *
 * {@snippet :
 * InstantProcedure op = AnatomicaApi.procedures().applyInstant(player,
 *         List.of(ProcedureStep.remove(BodyParts.LEFT_ARM)),
 *         ProcedureItemSink.dropAt(player.level(), player.position()), ProcedureCause.INJURY);
 * if (op.validation().isValid()) {
 *     op.acknowledgeAll().apply();
 * }
 * }
 */
@ApiStatus.NonExtendable
public interface InstantProcedure {
    /**
     * Returns the procedure that {@link #apply()} runs.
     *
     * @return the procedure
     */
    Procedure procedure();

    /**
     * Returns the validation result from when this handle was created.
     *
     * @return errors and warnings
     */
    ValidationResult validation();

    /**
     * Acknowledges some warnings, for example all except {@code fatal}.
     *
     * @param warnings warnings from {@link #validation()}
     * @return this handle
     */
    InstantProcedure acknowledge(Collection<ValidationMessage> warnings);

    /**
     * Acknowledges every warning in {@link #validation()}, fatal ones included.
     *
     * @return this handle
     */
    InstantProcedure acknowledgeAll();

    /**
     * Starts and completes the procedure. It is validated again, so a warning that appeared since then rejects it.
     *
     * @return the final validation result; {@link ValidationResult#isValid()} tells whether it was applied
     * @throws ProcedureRejectedException if it has errors or unacknowledged warnings, the body is locked, or a
     *         listener cancelled it
     */
    ValidationResult apply();
}
