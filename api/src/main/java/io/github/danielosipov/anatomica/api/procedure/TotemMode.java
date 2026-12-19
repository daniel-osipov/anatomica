package io.github.danielosipov.anatomica.api.procedure;

/**
 * What a held Totem of Undying does when a surgical complication would kill the patient (Spec 7.6).
 */
public enum TotemMode {
    /** The Totem is consumed, the patient survives, and the procedure completes. */
    GUARANTEED_SUCCESS,
    /** The Totem is consumed, the patient survives, and the procedure aborts. */
    SURVIVE_ONLY,
    /** The Totem does not trigger; the patient dies and the procedure aborts. */
    NO_EFFECT,
    /** The Totem is consumed, the patient survives, and the procedure keeps running for the mod to continue. */
    CUSTOM_HANDLING
}
