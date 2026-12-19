package io.github.danielosipov.anatomica.api.effect;

import com.google.gson.JsonObject;

/**
 * A custom effect action type, registered in {@link io.github.danielosipov.anatomica.api.AnatomicaRegistries#EFFECT_TYPE}.
 * Datapack JSON uses it inside a hook's or an active ability's {@code actions}, for example
 * {@code {"type": "mymod:acid_spit", "damage": 4}}.
 *
 * <p>Parsing happens on the server when datapacks load; clients never parse custom actions.
 */
@FunctionalInterface
public interface EffectType {
    /**
     * Parses one action object.
     *
     * @param params the action object, including {@code type}
     * @return the parsed action
     * @throws IllegalArgumentException with a message naming the problem if {@code params} is invalid
     */
    Action parse(JsonObject params);

    /**
     * A parsed action.
     */
    @FunctionalInterface
    interface Action {
        /**
         * Runs the action on the server thread.
         *
         * @param context what triggered the action
         */
        void run(EffectContext context);
    }
}
