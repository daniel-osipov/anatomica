package io.github.danielosipov.anatomica.api.procedure;

import java.util.Objects;

/**
 * Whether the patient holds a Totem of Undying and what it would do (Spec 7.6).
 *
 * @param available whether a Totem is in the patient's main or off hand
 * @param mode the mode that applies, after {@link ProcedureEvent.Totem} listeners
 */
public record TotemInfo(boolean available, TotemMode mode) {
    /**
     * Validates record invariants.
     */
    public TotemInfo {
        Objects.requireNonNull(mode, "mode");
    }
}
