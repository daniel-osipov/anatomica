package io.github.danielosipov.anatomica.core.condition;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.data.JsonFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Parses condition JSON (an object, or an array meaning {@code and}) using a {@link ConditionTypeRegistry}.
 * Factories read their fields with {@link JsonFields}, so they report errors the same way.
 */
public final class ConditionParser {
    private final ConditionTypeRegistry registry;

    public ConditionParser(ConditionTypeRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    public Condition parse(String source, String field, JsonElement json) {
        Objects.requireNonNull(json, "json");
        if (json.isJsonArray()) {
            JsonArray arr = json.getAsJsonArray();
            List<Condition> terms = new ArrayList<>(arr.size());
            for (int i = 0; i < arr.size(); i++) {
                terms.add(parse(source, field + "[" + i + "]", arr.get(i)));
            }
            return new BuiltInConditions.And(terms);
        }
        if (!json.isJsonObject()) {
            throw new DataValidationException(source, field, "Expected condition object or array");
        }
        JsonObject obj = json.getAsJsonObject();
        AnatomicaId type = JsonFields.at(source, field, obj).id("type");
        ConditionTypeRegistry.Factory factory = registry.factory(type)
                .orElseThrow(() -> new DataValidationException(source, field + ".type", "Unknown condition type '" + type + "'"));
        return factory.create(source, field, obj, this);
    }
}
