package io.github.danielosipov.anatomica.api.condition;

import com.google.gson.JsonObject;

/**
 * A custom condition type usable in implant {@code conditions} JSON as {@code {"type": "<registry id>", ...}}.
 *
 * <p>Register instances with a {@code DeferredRegister} for
 * {@link io.github.danielosipov.anatomica.api.AnatomicaRegistries#CONDITION_TYPE}. Conditions run on the server only.
 */
@FunctionalInterface
public interface ConditionType {
    /**
     * Parses one condition object at datapack load.
     *
     * @param json the whole condition object, including {@code type}
     * @return the parsed condition
     * @throws IllegalArgumentException if {@code json} is invalid; the message is reported with file and field
     */
    Condition parse(JsonObject json);

    /**
     * A parsed condition.
     */
    @FunctionalInterface
    interface Condition {
        /**
         * Evaluates the condition.
         *
         * @param context the body and the implant being checked
         * @return {@code true} if the condition holds
         */
        boolean test(ConditionContext context);
    }
}
