package io.github.danielosipov.anatomica.core.data;

import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The parsed value of every {@link ModelSections} entry together with the JSON it came from, so the effective config
 * can be synced as JSON and re-parsed by the same parser.
 */
public final class ModelConfigs {
    private record Entry(NamedJson source, Object value) {}

    private final Map<ModelSection<?>, Entry> entries;

    private ModelConfigs(Map<ModelSection<?>, Entry> entries) {
        this.entries = Map.copyOf(entries);
    }

    /** Parses every section strictly; each must be present and valid. */
    public static ModelConfigs parse(Map<ModelSection<?>, NamedJson> sources) {
        Map<ModelSection<?>, Entry> entries = new LinkedHashMap<>();
        for (ModelSection<?> section : ModelSections.ALL) {
            NamedJson source = sources.get(section);
            if (source == null) {
                throw new IllegalArgumentException("Missing model config " + section.path());
            }
            entries.put(section, new Entry(source, section.parse(source)));
        }
        return new ModelConfigs(entries);
    }

    /**
     * Parses the sections present in {@code sources}; an absent or invalid one keeps {@code fallback}'s value, and
     * invalid ones are reported to {@code errorLogger}.
     */
    public static ModelConfigs load(
            Map<ModelSection<?>, NamedJson> sources,
            ModelConfigs fallback,
            Consumer<String> errorLogger
    ) {
        Objects.requireNonNull(fallback, "fallback");
        Objects.requireNonNull(errorLogger, "errorLogger");
        Map<ModelSection<?>, Entry> entries = new LinkedHashMap<>();
        for (ModelSection<?> section : ModelSections.ALL) {
            Entry entry = fallback.entries.get(section);
            NamedJson source = sources.get(section);
            if (source != null) {
                try {
                    entry = new Entry(source, section.parse(source));
                } catch (DataValidationException ex) {
                    errorLogger.accept("Failed loading " + source.sourceName() + "; keeping fallback: " + ex.getMessage());
                }
            }
            entries.put(section, entry);
        }
        return new ModelConfigs(entries);
    }

    @SuppressWarnings("unchecked") // entries only ever holds a section's own parse result
    public <T> T get(ModelSection<T> section) {
        return (T) entry(section).value();
    }

    /** The JSON the current value was parsed from. */
    public NamedJson source(ModelSection<?> section) {
        return entry(section).source();
    }

    private Entry entry(ModelSection<?> section) {
        Entry entry = entries.get(section);
        if (entry == null) {
            throw new IllegalArgumentException("Undeclared model config " + section.path());
        }
        return entry;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ModelConfigs other && entries.equals(other.entries);
    }

    @Override
    public int hashCode() {
        return entries.hashCode();
    }

    @Override
    public String toString() {
        return "ModelConfigs" + entries.keySet();
    }
}
