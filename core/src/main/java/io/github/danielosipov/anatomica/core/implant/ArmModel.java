package io.github.danielosipov.anatomica.core.implant;

import java.util.Locale;

/**
 * Limb geometry a replacement texture is drawn on: the wearer's own, or forced slim (Alex) / wide (Steve).
 */
public enum ArmModel {
    WEARER,
    SLIM,
    WIDE;

    public static ArmModel fromWire(String value) {
        for (ArmModel model : values()) {
            if (model.wireName().equals(value)) {
                return model;
            }
        }
        throw new IllegalArgumentException("Unknown arm model '" + value + "' (expected wearer, slim or wide)");
    }

    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
