package io.github.danielosipov.anatomica.core.body;

import java.util.Locale;

/**
 * Lateral side of an anatomical part.
 */
public enum BodySide {
    LEFT,
    RIGHT,
    NONE;

    public static BodySide fromWire(String value) {
        return switch (value) {
            case "left" -> LEFT;
            case "right" -> RIGHT;
            case "none" -> NONE;
            default -> throw new IllegalArgumentException("Unknown body side '" + value + "'");
        };
    }

    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
