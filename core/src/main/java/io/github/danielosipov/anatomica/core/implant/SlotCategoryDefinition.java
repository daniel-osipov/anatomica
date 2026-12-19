package io.github.danielosipov.anatomica.core.implant;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Objects;

/**
 * A data-defined slot category (Spec 5); the library ships none.
 */
public record SlotCategoryDefinition(AnatomicaId id) {
    public SlotCategoryDefinition {
        Objects.requireNonNull(id, "id");
    }
}
