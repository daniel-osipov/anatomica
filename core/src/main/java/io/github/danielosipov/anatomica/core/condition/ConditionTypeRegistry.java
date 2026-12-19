package io.github.danielosipov.anatomica.core.condition;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable map of condition type IDs to factories; built-ins plus mod-registered types (Spec 17.2).
 */
public final class ConditionTypeRegistry {
    /**
     * Parses one condition object of a given type.
     */
    @FunctionalInterface
    public interface Factory {
        /**
         * @param source source file name for error messages
         * @param field JSON field path of {@code json}
         * @param json the condition object (including {@code type})
         * @param parser parser for nested conditions
         */
        Condition create(String source, String field, JsonObject json, ConditionParser parser);
    }

    private final Map<AnatomicaId, Factory> factories;

    private ConditionTypeRegistry(Map<AnatomicaId, Factory> factories) {
        this.factories = Map.copyOf(factories);
    }

    public static ConditionTypeRegistry builtIns() {
        return new ConditionTypeRegistry(BuiltInConditions.factories());
    }

    /**
     * Built-ins that depend on the body alone, without clocks or server-only registries: the types deficit rules may
     * use, so clients evaluate them exactly like the server (Spec 9.1).
     */
    public static ConditionTypeRegistry staticBuiltIns() {
        Map<AnatomicaId, Factory> next = new LinkedHashMap<>(BuiltInConditions.factories());
        next.remove(BuiltInConditions.COOLDOWN);
        return new ConditionTypeRegistry(next);
    }

    /**
     * Returns a copy with {@code factory} registered under {@code id}.
     *
     * @throws IllegalArgumentException if {@code id} is already registered
     */
    public ConditionTypeRegistry with(AnatomicaId id, Factory factory) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(factory, "factory");
        if (factories.containsKey(id)) {
            throw new IllegalArgumentException("Condition type '" + id + "' is already registered");
        }
        Map<AnatomicaId, Factory> next = new LinkedHashMap<>(factories);
        next.put(id, factory);
        return new ConditionTypeRegistry(next);
    }

    public Optional<Factory> factory(AnatomicaId id) {
        return Optional.ofNullable(factories.get(id));
    }
}
