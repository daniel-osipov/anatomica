package io.github.danielosipov.anatomica.core.procedure;

import io.github.danielosipov.anatomica.core.body.BodyState;
import java.util.List;
import java.util.Objects;

/**
 * Outcome of validating or committing a procedure.
 *
 * @param state the resulting body; for a failed commit, the unchanged input
 * @param emitted items leaving the body, in order (removed parts, replaced implants, cascades)
 */
public record ProcedureResult(BodyState state, List<ItemPayload> emitted, List<ProcedureMessage> messages) {
    public ProcedureResult {
        Objects.requireNonNull(state, "state");
        emitted = List.copyOf(Objects.requireNonNull(emitted, "emitted"));
        messages = List.copyOf(Objects.requireNonNull(messages, "messages"));
    }

    /** No errors (warnings allowed). */
    public boolean ok() {
        return messages.stream().noneMatch(m -> m.severity() == ProcedureMessage.Severity.ERROR);
    }

    /** Error codes, in order. */
    public List<String> errorCodes() {
        return messages.stream().filter(m -> m.severity() == ProcedureMessage.Severity.ERROR)
                .map(ProcedureMessage::code).toList();
    }

    public List<ProcedureMessage> warnings() {
        return messages.stream().filter(m -> m.severity() == ProcedureMessage.Severity.WARNING).toList();
    }
}
