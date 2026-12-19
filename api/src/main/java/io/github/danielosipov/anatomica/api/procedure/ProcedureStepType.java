package io.github.danielosipov.anatomica.api.procedure;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.api.body.BodyView;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;

/**
 * A custom procedure step type, registered into {@link io.github.danielosipov.anatomica.api.AnatomicaRegistries#PROCEDURE_STEP_TYPE}.
 * A custom step expands into built-in steps against the simulated body, so it can never put a body into a state
 * the built-in steps could not. Expanded steps may only install the custom step's declared inputs.
 */
@FunctionalInterface
public interface ProcedureStepType {
    /**
     * Expands one custom step.
     *
     * @param params the step's parameters
     * @param body the simulated body as left by the earlier steps of the procedure
     * @param inputs the items the step declared; expanded install steps may use each at most once
     * @return the built-in steps to run, or a rejection
     */
    Expansion expand(JsonObject params, BodyView body, List<ItemStack> inputs);

    /**
     * Built-in steps to run, or a rejection reported as an error at the custom step.
     *
     * @param steps the built-in steps (custom steps are not allowed)
     * @param rejection the error code and arguments, if the step is rejected
     */
    record Expansion(List<ProcedureStep> steps, Optional<Rejection> rejection) {
        /**
         * Copies the step list.
         */
        public Expansion {
            steps = List.copyOf(steps);
            Objects.requireNonNull(rejection, "rejection");
        }

        /**
         * Expands into the given steps.
         *
         * @param steps the built-in steps
         * @return the expansion
         */
        public static Expansion of(List<ProcedureStep> steps) {
            return new Expansion(steps, Optional.empty());
        }

        /**
         * Rejects the step with an error; translation key {@code anatomica.procedure.error.<code>}.
         *
         * @param code machine-readable error code
         * @param args translation arguments
         * @return the expansion
         */
        public static Expansion rejected(String code, List<String> args) {
            return new Expansion(List.of(), Optional.of(new Rejection(code, args)));
        }
    }

    /**
     * Why a custom step was rejected.
     *
     * @param code machine-readable error code
     * @param args translation arguments
     */
    record Rejection(String code, List<String> args) {
        /**
         * Copies the arguments.
         */
        public Rejection {
            Objects.requireNonNull(code, "code");
            args = List.copyOf(args);
        }
    }
}
