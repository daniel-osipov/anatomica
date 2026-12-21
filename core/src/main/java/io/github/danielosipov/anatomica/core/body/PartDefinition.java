package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.picking.Box;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Schema definition of an individual body part, organ, system, or anatomical region.
 *
 * @param guiMarker clickable box on the {@code renderBone} in the body GUI widget, in model pixels in the bone's local
 *                  space (eyes, ears); empty for parts picked by their whole bone or from a list
 */
public record PartDefinition(
        AnatomicaId id,
        PartKind kind,
        BodySide side,
        boolean removable,
        boolean replaceable,
        boolean visible,
        Set<AnatomicaId> defaultFunctions,
        Map<String, SlotDefinition> slots,
        RenderBone renderBone,
        Optional<Box> guiMarker
) {
    public PartDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(side, "side");
        Objects.requireNonNull(defaultFunctions, "defaultFunctions");
        Objects.requireNonNull(slots, "slots");
        Objects.requireNonNull(renderBone, "renderBone");
        Objects.requireNonNull(guiMarker, "guiMarker");
        if (guiMarker.isPresent() && renderBone == RenderBone.NONE) {
            throw new IllegalArgumentException("gui_marker requires a render_bone");
        }
        defaultFunctions = Set.copyOf(defaultFunctions);
        slots = Collections.unmodifiableMap(new LinkedHashMap<>(slots));
    }

    /** The side something in {@code slotId} is on; without a slot, or with one that names none, the part's own. */
    public BodySide sideOf(Optional<String> slotId) {
        return slotId.map(slots::get).flatMap(SlotDefinition::side).orElse(side);
    }
}
