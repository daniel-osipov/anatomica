package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.Objects;
import java.util.Optional;

/**
 * Extension slot socket defined on a natural part, region, or host implant.
 */
public record SlotDefinition(String id, Optional<AnatomicaId> category) {
    public SlotDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(category, "category");
        if (!SlotAddress.SLOT_ID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid slot id '" + id + "' (allowed: " + SlotAddress.SLOT_ID_PATTERN + ")");
        }
    }
}
