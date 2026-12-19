package io.github.danielosipov.anatomica.core.data;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * One kind of datapack content beside the body schema and the {@link ModelSection} configs: which files it reads, and
 * how they become a value. Sections are compared by identity: declare each once in {@link DatapackSections}.
 *
 * @param <T> the loaded value, immutable once {@linkplain #freeze frozen}
 */
public final class DatapackSection<T> {
    /** Loads a section; reports invalid files to {@code context} instead of throwing. */
    @FunctionalInterface
    public interface Loader<T> {
        /** @param fallback the value of the previously loaded pack */
        T load(DatapackSource source, DatapackContext context, T fallback);
    }

    private final String name;
    private final T empty;
    private final UnaryOperator<T> freeze;
    private final Loader<T> loader;

    /**
     * @param empty the value of a pack without this section
     * @param freeze returns an immutable copy
     */
    DatapackSection(String name, T empty, UnaryOperator<T> freeze, Loader<T> loader) {
        this.name = Objects.requireNonNull(name, "name");
        this.empty = freeze.apply(Objects.requireNonNull(empty, "empty"));
        this.freeze = freeze;
        this.loader = Objects.requireNonNull(loader, "loader");
    }

    /** A section of definitions by ID, kept in load order. */
    static <V> DatapackSection<Map<AnatomicaId, V>> definitions(String name, Loader<Map<AnatomicaId, V>> loader) {
        return new DatapackSection<>(name, Map.of(), map -> Collections.unmodifiableMap(new LinkedHashMap<>(map)), loader);
    }

    T empty() {
        return empty;
    }

    T freeze(T value) {
        return freeze.apply(Objects.requireNonNull(value, name));
    }

    T load(DatapackSource source, DatapackContext context, T fallback) {
        return loader.load(source, context, fallback);
    }

    @Override
    public String toString() {
        return name;
    }
}
