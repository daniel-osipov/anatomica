package io.github.danielosipov.anatomica.api.runtime;

/**
 * How an active ability is triggered.
 */
public enum AbilityInput {
    /** The player's hotkey for this ability, or the radial menu. */
    KEYBIND,
    /** Pressing jump while airborne. */
    MID_AIR_JUMP,
    /** The Vanilla attack input. */
    ATTACK,
    /** Two sneak presses in quick succession. */
    DOUBLE_SNEAK
}
