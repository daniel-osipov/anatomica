package io.github.danielosipov.anatomica.core.picking;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.body.PartKind;
import io.github.danielosipov.anatomica.core.body.RenderBone;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * How the body schema maps onto the model for the GUI (Spec 13). Each render bone is owned by its first limb or region
 * part; parts on the same bone with a {@code gui_marker} are picked through their marker box, and the rest (organs,
 * systems) are inner parts reachable only from the owner's sub-list.
 */
public final class PickableParts {
    private final Map<RenderBone, AnatomicaId> owners = new EnumMap<>(RenderBone.class);
    private final Map<RenderBone, Map<AnatomicaId, Box>> markers = new EnumMap<>(RenderBone.class);
    private final Map<AnatomicaId, List<AnatomicaId>> inner = new LinkedHashMap<>();
    private final Map<AnatomicaId, AnatomicaId> innerOwners = new LinkedHashMap<>();
    private final List<AnatomicaId> listOrder;
    private final Set<AnatomicaId> nested = new LinkedHashSet<>();

    private PickableParts(BodySchema schema) {
        for (PartDefinition part : schema.parts().values()) {
            RenderBone bone = part.renderBone();
            if (bone != RenderBone.NONE && (part.kind() == PartKind.LIMB || part.kind() == PartKind.REGION)) {
                owners.putIfAbsent(bone, part.id());
            }
        }
        for (PartDefinition part : schema.parts().values()) {
            RenderBone bone = part.renderBone();
            if (bone == RenderBone.NONE || part.id().equals(owners.get(bone))) {
                continue;
            }
            if (part.guiMarker().isPresent()) {
                markers.computeIfAbsent(bone, b -> new LinkedHashMap<>()).put(part.id(), part.guiMarker().get());
            } else if (owners.containsKey(bone)) {
                inner.computeIfAbsent(owners.get(bone), o -> new ArrayList<>()).add(part.id());
                innerOwners.put(part.id(), owners.get(bone));
            }
        }
        List<AnatomicaId> order = new ArrayList<>();
        for (RenderBone bone : RenderBone.values()) {
            AnatomicaId owner = owners.get(bone);
            if (owner == null) {
                continue;
            }
            order.add(owner);
            for (AnatomicaId child : markers(bone).keySet()) {
                order.add(child);
                nested.add(child);
            }
            for (AnatomicaId child : innerParts(owner)) {
                order.add(child);
                nested.add(child);
            }
        }
        for (AnatomicaId id : schema.parts().keySet()) {
            if (!order.contains(id)) {
                order.add(id);
            }
        }
        listOrder = List.copyOf(order);
    }

    public static PickableParts of(BodySchema schema) {
        return new PickableParts(Objects.requireNonNull(schema, "schema"));
    }

    /** The limb or region part picked when the bone itself is hit. */
    public Optional<AnatomicaId> boneOwner(RenderBone bone) {
        return Optional.ofNullable(owners.get(bone));
    }

    /** Marker boxes (bone pixels) of the parts on this bone, in schema order. */
    public Map<AnatomicaId, Box> markers(RenderBone bone) {
        return Collections.unmodifiableMap(markers.getOrDefault(bone, Map.of()));
    }

    /** Parts on the owner's bone that cannot be picked on the model. */
    public List<AnatomicaId> innerParts(AnatomicaId owner) {
        return List.copyOf(inner.getOrDefault(owner, List.of()));
    }

    /** The bone owner an inner part is listed under; empty for owners, markers and unattached parts. */
    public Optional<AnatomicaId> innerOwner(AnatomicaId part) {
        return Optional.ofNullable(innerOwners.get(part));
    }

    /** Every schema part once: bone owners top-down, each followed by its markers and inner parts, then the rest. */
    public List<AnatomicaId> listOrder() {
        return listOrder;
    }

    /** List indentation: 1 for markers and inner parts listed under their bone owner, otherwise 0. */
    public int depth(AnatomicaId part) {
        return nested.contains(part) ? 1 : 0;
    }
}
