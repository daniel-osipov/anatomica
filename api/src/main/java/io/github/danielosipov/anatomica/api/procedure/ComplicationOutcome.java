package io.github.danielosipov.anatomica.api.procedure;

/**
 * Result of {@link RunningProcedure#lethalComplication()}.
 */
public enum ComplicationOutcome {
    /** A {@link ProcedureEvent.Risk} listener prevented the complication; nothing happened. */
    PREVENTED,
    /** The patient could not be hurt (Creative, Spectator, or otherwise invulnerable); the procedure keeps running. */
    SPARED,
    /** The patient died; the procedure aborted with {@link ProcedureEvent.Abort.Reason#PATIENT_DIED}. */
    DIED,
    /**
     * A Totem saved the patient and the procedure was completed ({@link TotemMode#GUARANTEED_SUCCESS}). Completion
     * re-validates as usual: if that fails, the procedure aborts with
     * {@link ProcedureEvent.Abort.Reason#REVALIDATION_FAILED} instead, so check {@link RunningProcedure#isActive()} or
     * listen to {@link ProcedureEvent.Complete}.
     */
    TOTEM_SUCCESS,
    /** A Totem saved the patient and the procedure aborted ({@link TotemMode#SURVIVE_ONLY}). */
    TOTEM_SURVIVED,
    /** A Totem saved the patient and the procedure keeps running ({@link TotemMode#CUSTOM_HANDLING}). */
    TOTEM_CUSTOM
}
