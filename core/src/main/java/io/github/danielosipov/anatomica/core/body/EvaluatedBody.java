package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Complete evaluated anatomical state derived from a persisted {@link BodyState} and {@link BodySchema}.
 */
public final class EvaluatedBody {
    private final UUID ownerId;
    private final Map<AnatomicaId, EvaluatedPart> parts;
    private final Set<AnatomicaId> functions;
    private final Set<AnatomicaId> activeDeficits;
    private final Set<AnatomicaId> markers;
    private final boolean hasExtensions;
    private final BodyAppearance appearance;
    private final Map<SlotAddress, SlotDefinition> availableSlots;
    private final Set<SlotAddress> occupiedSlots;
    private final Set<UUID> activeInstanceIds;
    private final Set<UUID> inactiveInstanceIds;

    public EvaluatedBody(
            UUID ownerId,
            Map<AnatomicaId, EvaluatedPart> parts,
            Set<AnatomicaId> functions,
            Set<AnatomicaId> activeDeficits,
            Set<AnatomicaId> markers,
            boolean hasExtensions,
            BodyAppearance appearance
    ) {
        this(ownerId, parts, functions, activeDeficits, markers, hasExtensions, appearance, Map.of(), Set.of(), Set.of());
    }

    /**
     * @param availableSlots slots that currently exist on the body, keyed by address
     * @param occupiedSlots addresses held by any installed instance, known or not
     * @param activeInstanceIds known instances attached to an existing target or slot
     */
    public EvaluatedBody(
            UUID ownerId,
            Map<AnatomicaId, EvaluatedPart> parts,
            Set<AnatomicaId> functions,
            Set<AnatomicaId> activeDeficits,
            Set<AnatomicaId> markers,
            boolean hasExtensions,
            BodyAppearance appearance,
            Map<SlotAddress, SlotDefinition> availableSlots,
            Set<SlotAddress> occupiedSlots,
            Set<UUID> activeInstanceIds
    ) {
        this(ownerId, parts, functions, activeDeficits, markers, hasExtensions, appearance, availableSlots, occupiedSlots,
                activeInstanceIds, Set.of());
    }

    /**
     * @param inactiveInstanceIds installed instances with at least one inactive reason (Spec 8.4)
     */
    public EvaluatedBody(
            UUID ownerId,
            Map<AnatomicaId, EvaluatedPart> parts,
            Set<AnatomicaId> functions,
            Set<AnatomicaId> activeDeficits,
            Set<AnatomicaId> markers,
            boolean hasExtensions,
            BodyAppearance appearance,
            Map<SlotAddress, SlotDefinition> availableSlots,
            Set<SlotAddress> occupiedSlots,
            Set<UUID> activeInstanceIds,
            Set<UUID> inactiveInstanceIds
    ) {
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.parts = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(parts, "parts")));
        this.functions = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(functions, "functions")));
        this.activeDeficits = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(activeDeficits, "activeDeficits")));
        this.markers = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(markers, "markers")));
        this.hasExtensions = hasExtensions;
        this.appearance = Objects.requireNonNull(appearance, "appearance");
        this.availableSlots = Collections.unmodifiableMap(new LinkedHashMap<>(availableSlots));
        this.occupiedSlots = Collections.unmodifiableSet(new LinkedHashSet<>(occupiedSlots));
        this.activeInstanceIds = Collections.unmodifiableSet(new LinkedHashSet<>(activeInstanceIds));
        this.inactiveInstanceIds = Collections.unmodifiableSet(new LinkedHashSet<>(inactiveInstanceIds));
    }

    public Map<SlotAddress, SlotDefinition> availableSlots() {
        return availableSlots;
    }

    public Set<SlotAddress> occupiedSlots() {
        return occupiedSlots;
    }

    /** Known instances attached to an existing target or slot, inactive ones included. */
    public Set<UUID> activeInstanceIds() {
        return activeInstanceIds;
    }

    /** Installed instances with at least one inactive reason. */
    public Set<UUID> inactiveInstanceIds() {
        return inactiveInstanceIds;
    }

    /** Whether an instance is attached and has no inactive reason, so its functions, effects, and abilities apply. */
    public boolean isEffective(UUID instanceId) {
        return activeInstanceIds.contains(instanceId) && !inactiveInstanceIds.contains(instanceId);
    }

    public UUID ownerId() {
        return ownerId;
    }

    public Optional<EvaluatedPart> part(AnatomicaId partId) {
        Objects.requireNonNull(partId, "partId");
        return Optional.ofNullable(parts.get(partId));
    }

    public Map<AnatomicaId, EvaluatedPart> parts() {
        return parts;
    }

    public Set<AnatomicaId> functions() {
        return functions;
    }

    public Set<AnatomicaId> activeDeficits() {
        return activeDeficits;
    }

    public Set<AnatomicaId> markers() {
        return markers;
    }

    public BodyAppearance appearance() {
        return appearance;
    }

    public boolean isUnmodified(Set<AnatomicaId> ignoredMarkers) {
        Objects.requireNonNull(ignoredMarkers, "ignoredMarkers");
        if (hasExtensions) {
            return false;
        }
        for (AnatomicaId bodyMarker : markers) {
            if (!ignoredMarkers.contains(bodyMarker)) {
                return false;
            }
        }
        for (EvaluatedPart part : parts.values()) {
            if (part.state() != CorePartState.NATURAL) {
                return false;
            }
            OriginRecord origin = part.origin().orElse(OriginRecord.SELF);
            boolean selfOrigin = switch (origin) {
                case OriginRecord.Self() -> true;
                case OriginRecord.Player(var uuid, var ignoredName) -> uuid.equals(ownerId);
                case OriginRecord.Mob(var ignoredType) -> false;
            };
            if (!selfOrigin) {
                return false;
            }
            for (AnatomicaId partMarker : part.markers()) {
                if (!ignoredMarkers.contains(partMarker)) {
                    return false;
                }
            }
        }
        return true;
    }
}
