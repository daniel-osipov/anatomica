package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Objects;

/**
 * Data-driven definition of an anatomical function.
 */
public record FunctionDefinition(AnatomicaId id) {
    public FunctionDefinition {
        Objects.requireNonNull(id, "id");
    }
}
