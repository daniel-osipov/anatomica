package io.github.danielosipov.anatomica.core.ability;

/**
 * How an active ability is triggered (Spec 8.3).
 */
public enum AbilityInput {
    /** The player's hotkey for this ability, or the radial menu. */
    KEYBIND("keybind"),
    /** Pressing jump while airborne. */
    MID_AIR_JUMP("mid_air_jump"),
    /** The Vanilla attack input, including air swings. */
    ATTACK("attack"),
    /** Two sneak presses within the configured window, detected server-side. */
    DOUBLE_SNEAK("double_sneak");

    private final String wireName;

    AbilityInput(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    public static AbilityInput fromWire(String wire) {
        for (AbilityInput input : values()) {
            if (input.wireName.equals(wire)) {
                return input;
            }
        }
        throw new IllegalArgumentException("Unknown ability input '" + wire
                + "' (expected keybind, mid_air_jump, attack or double_sneak)");
    }
}
