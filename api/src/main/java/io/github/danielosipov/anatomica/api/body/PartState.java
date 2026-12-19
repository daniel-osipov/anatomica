package io.github.danielosipov.anatomica.api.body;

/**
 * Anatomical state of an individual body part or organ.
 */
public enum PartState {
    /** Natural biological part (either original or transplanted). */
    NATURAL,
    /** Part has been removed and not replaced. */
    MISSING,
    /** Part has been replaced by a replacement implant. */
    REPLACED
}
