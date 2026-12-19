package io.github.danielosipov.anatomica.core.procedure;

import java.util.List;
import java.util.Objects;

/**
 * Machine-readable validation message (Spec 7.3). The translation key is
 * {@code anatomica.procedure.<severity>.<code>} and {@code args} fill its placeholders.
 *
 * @param stepIndex index of the step that produced it, or {@link #BODY_WIDE}
 */
public record ProcedureMessage(Severity severity, String code, int stepIndex, List<String> args) {
    public static final int BODY_WIDE = -1;

    public enum Severity {
        ERROR,
        WARNING
    }

    public ProcedureMessage {
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(code, "code");
        args = List.copyOf(Objects.requireNonNull(args, "args"));
    }
}
