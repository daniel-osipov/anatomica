package io.github.danielosipov.anatomica.api.body;

/**
 * Whether an implant replaces a body part or occupies an extension slot.
 */
public enum ImplantKind {
    /** Swaps out a body part (for example a cybernetic arm instead of an arm). */
    REPLACEMENT,
    /** Occupies an extension slot (for example arm blades or a secondary heart). */
    EXTENSION
}
