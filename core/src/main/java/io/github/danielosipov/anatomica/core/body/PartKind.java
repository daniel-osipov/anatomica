package io.github.danielosipov.anatomica.core.body;

import java.util.Locale;

/**
 * Structural category of a body part or region in the body schema.
 */
public enum PartKind {
    LIMB,
    ORGAN,
    SYSTEM,
    REGION;

    public static PartKind fromWire(String value) {
        return switch (value) {
            case "limb" -> LIMB;
            case "organ" -> ORGAN;
            case "system" -> SYSTEM;
            case "region" -> REGION;
            default -> throw new IllegalArgumentException("Unknown part kind '" + value + "'");
        };
    }

    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
