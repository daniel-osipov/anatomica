package io.github.danielosipov.anatomica.core.loadout;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.Objects;
import java.util.Optional;

/**
 * One implant of a {@link Loadout}.
 *
 * @param part the part a replacement replaces; without it, its first target that has no replacement yet
 * @param slot the part slot an extension goes into; without it, the first free slot it fits
 */
public record ImplantEntry(AnatomicaId implantId, Optional<String> variant, Optional<AnatomicaId> part,
        Optional<SlotAddress.PartSlot> slot) {
    public ImplantEntry {
        Objects.requireNonNull(implantId, "implantId");
        Objects.requireNonNull(variant, "variant");
        Objects.requireNonNull(part, "part");
        Objects.requireNonNull(slot, "slot");
        if (part.isPresent() && slot.isPresent()) {
            throw new IllegalArgumentException("An implant goes onto a part or into a slot, not both");
        }
    }
}
