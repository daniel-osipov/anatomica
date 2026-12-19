package io.github.danielosipov.anatomica.core.ability;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A key or mouse button with modifiers (Spec 8.3). Codes are GLFW's. {@link #toString()} and {@link #parse} use one
 * name such as {@code ctrl+g} or {@code mouse4}, which storage, packets and commands share; the names are those of a
 * US keyboard, like the codes.
 *
 * @param code a GLFW key code that is not a modifier key, or a GLFW mouse button (0 is left)
 */
public record Hotkey(Device device, int code, boolean ctrl, boolean alt, boolean shift) {
    public enum Device { KEYBOARD, MOUSE }

    /** {@code GLFW_KEY_SPACE}, the lowest key code. */
    public static final int MIN_KEY = 32;
    /** {@code GLFW_KEY_LAST}. */
    public static final int MAX_KEY = 348;
    /** {@code GLFW_MOUSE_BUTTON_LAST}. */
    public static final int MAX_MOUSE = 7;
    /** {@code GLFW_KEY_LEFT_SHIFT} to {@code GLFW_KEY_RIGHT_SUPER}. */
    private static final int FIRST_MODIFIER_KEY = 340;
    private static final int LAST_MODIFIER_KEY = 347;

    private static final String MOUSE_PREFIX = "mouse";
    private static final String CODE_PREFIX = "key_";
    private static final Map<Integer, String> NAMES = new LinkedHashMap<>();
    private static final Map<String, Integer> CODES = new HashMap<>();

    static {
        for (char c = 'a'; c <= 'z'; c++) {
            name(Character.toUpperCase(c), String.valueOf(c));
        }
        for (char c = '0'; c <= '9'; c++) {
            name(c, String.valueOf(c));
        }
        name(32, "space");
        name(39, "apostrophe");
        name(44, "comma");
        name(45, "minus");
        name(46, "period");
        name(47, "slash");
        name(59, "semicolon");
        name(61, "equal");
        name(91, "left_bracket");
        name(92, "backslash");
        name(93, "right_bracket");
        name(96, "grave");
        String[] navigation = {"escape", "enter", "tab", "backspace", "insert", "delete", "right", "left", "down", "up",
                "page_up", "page_down", "home", "end"};
        names(256, navigation);
        names(280, "caps_lock", "scroll_lock", "num_lock", "print_screen", "pause");
        for (int i = 1; i <= 25; i++) {
            name(289 + i, "f" + i);
        }
        for (int i = 0; i <= 9; i++) {
            name(320 + i, "kp_" + i);
        }
        names(330, "kp_decimal", "kp_divide", "kp_multiply", "kp_subtract", "kp_add", "kp_enter", "kp_equal");
        name(348, "menu");
    }

    private static void names(int first, String... names) {
        for (int i = 0; i < names.length; i++) {
            name(first + i, names[i]);
        }
    }

    private static void name(int code, String name) {
        NAMES.put(code, name);
        CODES.put(name, code);
    }

    /**
     * @throws IllegalArgumentException if {@code code} is out of range or a modifier key
     */
    public Hotkey {
        Objects.requireNonNull(device, "device");
        boolean valid = device == Device.MOUSE ? code >= 0 && code <= MAX_MOUSE
                : code >= MIN_KEY && code <= MAX_KEY && !isModifierKey(code);
        if (!valid) {
            throw new IllegalArgumentException("Invalid " + device.name().toLowerCase(Locale.ROOT) + " code " + code);
        }
    }

    /** A key without modifiers. */
    public static Hotkey key(int code) {
        return new Hotkey(Device.KEYBOARD, code, false, false, false);
    }

    /** A mouse button without modifiers. */
    public static Hotkey mouse(int button) {
        return new Hotkey(Device.MOUSE, button, false, false, false);
    }

    /** Whether {@code code} is a Shift, Ctrl, Alt or Super key, which only counts together with another key. */
    public static boolean isModifierKey(int code) {
        return code >= FIRST_MODIFIER_KEY && code <= LAST_MODIFIER_KEY;
    }

    public boolean hasModifiers() {
        return ctrl || alt || shift;
    }

    /** Whether it is the left or right mouse button, with or without modifiers. */
    public boolean isMainMouseButton() {
        return device == Device.MOUSE && code <= 1;
    }

    /** Whether both are the same key or button, whatever their modifiers. */
    public boolean sameKey(Hotkey other) {
        return device == other.device && code == other.code;
    }

    /**
     * @param raw modifiers in any order, then one key, joined by {@code +}; case does not matter
     * @throws IllegalArgumentException if {@code raw} names no valid hotkey
     */
    public static Hotkey parse(String raw) {
        String[] tokens = raw.toLowerCase(Locale.ROOT).split("\\+", -1);
        boolean ctrl = false;
        boolean alt = false;
        boolean shift = false;
        for (int i = 0; i < tokens.length - 1; i++) {
            boolean repeated = switch (tokens[i]) {
                case "ctrl" -> ctrl;
                case "alt" -> alt;
                case "shift" -> shift;
                default -> throw new IllegalArgumentException("Unknown modifier '" + tokens[i] + "' in '" + raw + "'");
            };
            if (repeated) {
                throw new IllegalArgumentException("Repeated modifier '" + tokens[i] + "' in '" + raw + "'");
            }
            ctrl |= tokens[i].equals("ctrl");
            alt |= tokens[i].equals("alt");
            shift |= tokens[i].equals("shift");
        }
        String key = tokens[tokens.length - 1];
        Integer named = CODES.get(key);
        if (named != null) {
            return new Hotkey(Device.KEYBOARD, named, ctrl, alt, shift);
        }
        if (key.startsWith(MOUSE_PREFIX)) {
            return new Hotkey(Device.MOUSE, number(raw, key.substring(MOUSE_PREFIX.length())) - 1, ctrl, alt, shift);
        }
        if (key.startsWith(CODE_PREFIX)) {
            return new Hotkey(Device.KEYBOARD, number(raw, key.substring(CODE_PREFIX.length())), ctrl, alt, shift);
        }
        throw new IllegalArgumentException("Unknown key '" + key + "' in '" + raw + "'");
    }

    private static int number(String raw, String digits) {
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Unknown key in '" + raw + "'", ex);
        }
    }

    /** {@link #parse}, or empty if {@code raw} names no valid hotkey. */
    public static Optional<Hotkey> tryParse(String raw) {
        try {
            return Optional.of(parse(raw));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    @Override
    public String toString() {
        return (ctrl ? "ctrl+" : "") + (alt ? "alt+" : "") + (shift ? "shift+" : "")
                + (device == Device.MOUSE ? MOUSE_PREFIX + (code + 1) : NAMES.getOrDefault(code, CODE_PREFIX + code));
    }
}
