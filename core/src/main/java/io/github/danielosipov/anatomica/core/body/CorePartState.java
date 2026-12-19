package io.github.danielosipov.anatomica.core.body;

import java.util.Locale;

/**
 * Pure-Java representation of a body part's anatomical state.
 */
public enum CorePartState {
    NATURAL,
    MISSING,
    REPLACED;

    public static CorePartState fromWire(String value) {
        return switch (value) {
            case "natural" -> NATURAL;
            case "missing" -> MISSING;
            case "replaced" -> REPLACED;
            default -> throw new IllegalArgumentException("Unknown part state '" + value + "'");
        };
    }

    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
