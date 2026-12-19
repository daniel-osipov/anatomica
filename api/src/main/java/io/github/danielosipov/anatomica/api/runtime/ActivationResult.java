package io.github.danielosipov.anatomica.api.runtime;

/**
 * The outcome of an ability activation attempt.
 */
public enum ActivationResult {
    /** The ability ran (a toggle switched): costs were spent and its cooldown started. */
    SUCCESS,
    /** No such implant instance is installed. */
    UNKNOWN_INSTANCE,
    /** The instance's implant offers no such ability. */
    UNKNOWN_ABILITY,
    /** The instance is not attached to an existing target or slot. */
    NOT_ATTACHED,
    /**
     * The instance is disabled.
     *
     * @deprecated never returned since inactive reasons replaced the disabled state; see {@link #INACTIVE}. Removed
     *     in 1.0.
     */
    @Deprecated
    DISABLED,
    /** The instance has an inactive reason, or a toggle that controls the ability is off. */
    INACTIVE,
    /** The ability's {@code requirements} do not hold. */
    REQUIREMENTS_NOT_MET,
    /** The ability's cooldown has not elapsed. */
    ON_COOLDOWN,
    /** A pool resource is short. */
    INSUFFICIENT_RESOURCES,
    /** An {@link AbilityEvent.Activate} listener cancelled it. */
    CANCELLED
}
