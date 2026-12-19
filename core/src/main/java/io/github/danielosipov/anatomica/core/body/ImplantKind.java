package io.github.danielosipov.anatomica.core.body;

import java.util.Locale;

/**
 * Whether an implant replaces a body part/organ or occupies an extension slot.
 */
public enum ImplantKind {
    REPLACEMENT,
    EXTENSION;

    public static ImplantKind fromWire(String value) {
        return switch (value) {
            case "replacement" -> REPLACEMENT;
            case "extension" -> EXTENSION;
            default -> throw new IllegalArgumentException("Unknown implant kind '" + value + "'");
        };
    }

    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
