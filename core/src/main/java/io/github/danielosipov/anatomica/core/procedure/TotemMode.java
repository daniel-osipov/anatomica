package io.github.danielosipov.anatomica.core.procedure;

import java.util.Locale;

/**
 * What a held Totem of Undying does when surgical risk would kill the patient (Spec 7.6).
 */
public enum TotemMode {
    /** Totem consumed, patient survives, procedure succeeds. */
    GUARANTEED_SUCCESS,
    /** Totem consumed, patient survives, procedure fails. */
    SURVIVE_ONLY,
    /** Totem does not trigger; the patient dies. */
    NO_EFFECT,
    /** Totem consumed, patient survives, the mod decides how the running procedure continues. */
    CUSTOM_HANDLING;

    public static TotemMode fromWire(String value) {
        for (TotemMode mode : values()) {
            if (mode.wireName().equals(value)) {
                return mode;
            }
        }
        throw new IllegalArgumentException("Unknown totem mode '" + value + "'");
    }

    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
