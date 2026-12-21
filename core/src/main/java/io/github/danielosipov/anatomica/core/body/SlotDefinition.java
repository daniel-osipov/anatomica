package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.Objects;
import java.util.Optional;

/**
 * Extension slot socket defined on a natural part, region, or host implant.
 *
 * @param side which way mirrored cuboids face in this slot; empty for the side of the part (Spec 11.3)
 */
public record SlotDefinition(String id, Optional<AnatomicaId> category, Optional<BodySide> side) {
    public SlotDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(side, "side");
        if (!SlotAddress.SLOT_ID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid slot id '" + id + "' (allowed: " + SlotAddress.SLOT_ID_PATTERN + ")");
        }
    }

    /** A slot on the side of its part. */
    public SlotDefinition(String id, Optional<AnatomicaId> category) {
        this(id, category, Optional.empty());
    }
}
