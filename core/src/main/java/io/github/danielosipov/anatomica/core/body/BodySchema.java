package io.github.danielosipov.anatomica.core.body;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable data-driven definition of all body parts, regions, and functions.
 */
public final class BodySchema {
    private final Map<AnatomicaId, PartDefinition> parts;
    private final Map<AnatomicaId, FunctionDefinition> functions;
    private final Optional<JsonObject> source;

    /** A schema built in code, without source JSON; it cannot be sent to clients. */
    public BodySchema(
            Map<AnatomicaId, PartDefinition> parts,
            Map<AnatomicaId, FunctionDefinition> functions
    ) {
        this(parts, functions, Optional.empty());
    }

    /**
     * @param source the merged JSON this schema was parsed from: {@code {"functions": {id: json}, "body": json}},
     *               which {@code BodySchemaJsonLoader.fromSource} parses back into an equal schema
     */
    public BodySchema(
            Map<AnatomicaId, PartDefinition> parts,
            Map<AnatomicaId, FunctionDefinition> functions,
            Optional<JsonObject> source
    ) {
        Objects.requireNonNull(parts, "parts");
        Objects.requireNonNull(functions, "functions");
        Objects.requireNonNull(source, "source");
        this.parts = Collections.unmodifiableMap(new LinkedHashMap<>(parts));
        this.functions = Collections.unmodifiableMap(new LinkedHashMap<>(functions));
        this.source = source.map(JsonObject::deepCopy);
    }

    public Map<AnatomicaId, PartDefinition> parts() {
        return parts;
    }

    public Map<AnatomicaId, FunctionDefinition> functions() {
        return functions;
    }

    /** The merged source JSON (copy), if this schema was loaded from data. */
    public Optional<JsonObject> source() {
        return source.map(JsonObject::deepCopy);
    }

    public Optional<PartDefinition> part(AnatomicaId partId) {
        Objects.requireNonNull(partId, "partId");
        return Optional.ofNullable(parts.get(partId));
    }

    public boolean isRemovable(AnatomicaId partId) {
        PartDefinition def = parts.get(partId);
        return def != null && def.removable();
    }

    public Map<AnatomicaId, PartDefinition> visibleParts() {
        Map<AnatomicaId, PartDefinition> visible = new LinkedHashMap<>();
        for (Map.Entry<AnatomicaId, PartDefinition> entry : parts.entrySet()) {
            if (entry.getValue().visible()) {
                visible.put(entry.getKey(), entry.getValue());
            }
        }
        return Collections.unmodifiableMap(visible);
    }
}
