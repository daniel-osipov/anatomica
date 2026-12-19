package io.github.danielosipov.anatomica.core.data;

import com.google.gson.JsonObject;
import java.util.Objects;

/**
 * One single-file model config, {@code data/anatomica/<path>}, and how to parse it. Sections are compared by
 * identity: declare each once in {@link ModelSections}.
 *
 * @param <T> the parsed config type
 */
public final class ModelSection<T> {
    /** Parses a section's JSON; throws {@link DataValidationException} naming the field on invalid data. */
    @FunctionalInterface
    public interface Parser<T> {
        T parse(String source, JsonObject json);
    }

    private final String path;
    private final Parser<T> parser;

    public ModelSection(String path, Parser<T> parser) {
        this.path = Objects.requireNonNull(path, "path");
        this.parser = Objects.requireNonNull(parser, "parser");
    }

    /** Resource path below {@code data/anatomica/}, for example {@code model/decay.json}. */
    public String path() {
        return path;
    }

    T parse(BodySchemaJsonLoader.NamedJson source) {
        return parser.parse(source.sourceName(), source.json());
    }

    @Override
    public String toString() {
        return path;
    }
}
