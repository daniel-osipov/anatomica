package io.github.danielosipov.anatomica.api.runtime;

/**
 * The outcome of assigning a hotkey to an ability.
 */
public enum BindResult {
    /** The hotkey was stored or cleared. */
    OK,
    /** No such implant instance is installed. */
    UNKNOWN_INSTANCE,
    /** The instance's implant offers no such ability. */
    UNKNOWN_ABILITY,
    /** The ability is triggered by a Vanilla input, not a keybind. */
    NOT_KEYBIND
}
