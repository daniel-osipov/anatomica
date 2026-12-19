package io.github.danielosipov.anatomica.core.loadout;

import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.Map;
import java.util.Optional;

/** Picks a slot for an extension that does not name one. */
public final class FreeSlots {
    private FreeSlots() {}

    /** The first free slot of {@code body} that {@code extension} fits. */
    public static Optional<SlotAddress> first(EvaluatedBody body, ImplantDefinition extension) {
        return body.availableSlots().entrySet().stream()
                .filter(slot -> !body.occupiedSlots().contains(slot.getKey()))
                .filter(slot -> extension.fits(slot.getValue().category()))
                .map(Map.Entry::getKey)
                .findFirst();
    }
}
