package io.github.danielosipov.anatomica.api.procedure;

import java.util.List;
import java.util.Objects;
import net.minecraft.network.chat.Component;

/**
 * A structured validation message with a machine-readable code and translatable text.
 *
 * @param severity whether the message blocks the procedure
 * @param code machine-readable code, for example {@code slot_occupied} or {@code cascade_removal}
 * @param stepIndex index of the step that produced it, or {@link #BODY_WIDE}
 * @param args raw arguments of the message (IDs, slot addresses)
 * @param text translatable text for display
 */
public record ValidationMessage(Severity severity, String code, int stepIndex, List<String> args, Component text) {
    /** Step index of messages about the whole body rather than one step. */
    public static final int BODY_WIDE = -1;

    /**
     * Message severity.
     */
    public enum Severity {
        /** Blocks the procedure. */
        ERROR,
        /** Permitted but risky; must be acknowledged when starting. */
        WARNING
    }

    /**
     * Validates record invariants and copies arguments.
     */
    public ValidationMessage {
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(text, "text");
        args = List.copyOf(Objects.requireNonNull(args, "args"));
    }

    /**
     * Returns whether this message blocks the procedure.
     *
     * @return {@code true} for errors
     */
    public boolean isError() {
        return severity == Severity.ERROR;
    }
}
