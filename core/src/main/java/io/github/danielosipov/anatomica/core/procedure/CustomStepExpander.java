package io.github.danielosipov.anatomica.core.procedure;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A custom procedure step type (Spec 17.2): expands into built-in steps against the simulated body. Expansions may
 * only install items the step declared as inputs, and may not contain further custom steps.
 */
@FunctionalInterface
public interface CustomStepExpander {
    Expansion expand(JsonObject params, EvaluatedBody body, BodyState state, List<ItemPayload> inputs);

    /** Built-in steps to run, or a rejection reported as an error at the custom step. */
    record Expansion(List<ProcedureStep> steps, Optional<Rejection> rejection) {
        public Expansion {
            steps = List.copyOf(steps);
            Objects.requireNonNull(rejection, "rejection");
        }

        public static Expansion of(List<ProcedureStep> steps) {
            return new Expansion(steps, Optional.empty());
        }

        public static Expansion rejected(String code, List<String> args) {
            return new Expansion(List.of(), Optional.of(new Rejection(code, args)));
        }
    }

    record Rejection(String code, List<String> args) {
        public Rejection {
            Objects.requireNonNull(code, "code");
            args = List.copyOf(args);
        }
    }
}
