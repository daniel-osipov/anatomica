package io.github.danielosipov.anatomica.api.runtime;

import java.util.Objects;

/**
 * A key or mouse button with optional modifiers that triggers an ability (Spec 8.3). Codes are GLFW key and mouse
 * button codes, so they also work on a server.
 *
 * @param device what {@code code} refers to
 * @param code a GLFW key code from {@value #MIN_KEY} to {@value #MAX_KEY} that is no modifier key, or a mouse
 *        button from 0 to {@value #MAX_MOUSE}
 * @param ctrl whether Ctrl must be held
 * @param alt whether Alt must be held
 * @param shift whether Shift must be held
 */
public record Hotkey(Device device, int code, boolean ctrl, boolean alt, boolean shift) {
    /** The lowest GLFW key code ({@code GLFW_KEY_SPACE}). */
    public static final int MIN_KEY = 32;
    /** The highest GLFW key code ({@code GLFW_KEY_LAST}). */
    public static final int MAX_KEY = 348;
    /** The highest GLFW mouse button. */
    public static final int MAX_MOUSE = 7;

    /**
     * The input device.
     */
    public enum Device {
        /** A keyboard key. */
        KEYBOARD,
        /** A mouse button. */
        MOUSE
    }

    /**
     * Validates record invariants.
     */
    public Hotkey {
        Objects.requireNonNull(device, "device");
        boolean valid = device == Device.KEYBOARD ? code >= MIN_KEY && code <= MAX_KEY && !isModifierKey(code)
                : code >= 0 && code <= MAX_MOUSE;
        if (!valid) {
            throw new IllegalArgumentException("No such " + device + " code: " + code);
        }
    }

    /** Whether {@code code} is {@code GLFW_KEY_LEFT_SHIFT} to {@code GLFW_KEY_RIGHT_SUPER}. */
    private static boolean isModifierKey(int code) {
        return code >= 340 && code <= 347;
    }

    /**
     * Creates a hotkey for a keyboard key without modifiers.
     *
     * @param code the GLFW key code
     * @return the hotkey
     */
    public static Hotkey key(int code) {
        return new Hotkey(Device.KEYBOARD, code, false, false, false);
    }

    /**
     * Creates a hotkey for a mouse button without modifiers.
     *
     * @param button the GLFW mouse button
     * @return the hotkey
     */
    public static Hotkey mouse(int button) {
        return new Hotkey(Device.MOUSE, button, false, false, false);
    }
}
