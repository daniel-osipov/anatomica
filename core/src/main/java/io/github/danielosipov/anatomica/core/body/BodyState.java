package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable persisted anatomical state conforming to Storage Format v1 (Spec 15.1).
 */
public record BodyState(
        int formatVersion,
        Map<AnatomicaId, PartRecord> parts,
        Map<AnatomicaId, String> markers,
        Map<UUID, ImplantInstanceRecord> implants,
        long lastProcedureWorldTime,
        long lastProcedurePlayTime,
        Map<AnatomicaId, PoolResourceRecord> resources,
        Map<AnatomicaId, Integer> graceTimers
) {
    public static final int FORMAT_VERSION = 1;

    private static final BodyState EMPTY = new BodyState(
            FORMAT_VERSION,
            Map.of(),
            Map.of(),
            Map.of(),
            0L,
            0L,
            Map.of(),
            Map.of()
    );

    public BodyState {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("Expected formatVersion " + FORMAT_VERSION + ", got " + formatVersion);
        }
        Objects.requireNonNull(parts, "parts");
        Objects.requireNonNull(markers, "markers");
        Objects.requireNonNull(implants, "implants");
        Objects.requireNonNull(resources, "resources");
        Objects.requireNonNull(graceTimers, "graceTimers");

        parts = Collections.unmodifiableMap(new LinkedHashMap<>(parts));
        markers = Collections.unmodifiableMap(new LinkedHashMap<>(markers));
        implants = Collections.unmodifiableMap(new LinkedHashMap<>(implants));
        resources = Collections.unmodifiableMap(new LinkedHashMap<>(resources));
        graceTimers = Collections.unmodifiableMap(new LinkedHashMap<>(graceTimers));
    }

    public static BodyState empty() {
        return EMPTY;
    }

    /**
     * Returns a copy with {@code partId} updated to {@code targetState} (NATURAL or MISSING in M1).
     *
     * <p>Value-level fixture: it drops a replacement instance but does not cascade its extensions, emit items or fire
     * events. Live bodies change anatomy only through {@code ProcedureEngine} (Spec 17.1).
     *
     * @throws IllegalArgumentException if {@code partId} is unknown, {@code targetState} is unsupported
     *         here, or attempting to set a non-removable part to {@code MISSING}
     */
    public BodyState withPartState(BodySchema schema, AnatomicaId partId, CorePartState targetState) {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(partId, "partId");
        Objects.requireNonNull(targetState, "targetState");

        PartDefinition def = schema.part(partId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown body part '" + partId + "'"));
        if (targetState == CorePartState.MISSING && !def.removable()) {
            throw new IllegalArgumentException("Body part '" + partId + "' is not removable");
        }
        if (targetState == CorePartState.REPLACED) {
            throw new IllegalArgumentException("Part '" + partId + "' cannot be set to REPLACED without an implant instance");
        }

        PartRecord current = parts.getOrDefault(partId, PartRecord.DEFAULT_NATURAL);
        Map<AnatomicaId, PartRecord> nextParts = new LinkedHashMap<>(parts);
        Map<UUID, ImplantInstanceRecord> nextImplants = new LinkedHashMap<>(implants);

        if (current.replacementInstanceId().isPresent()) {
            nextImplants.remove(current.replacementInstanceId().get());
        }

        PartRecord updated = new PartRecord(
                targetState,
                OriginRecord.SELF,
                Optional.empty(),
                current.markers()
        );
        if (updated.isDefaultNatural()) {
            nextParts.remove(partId);
        } else {
            nextParts.put(partId, updated);
        }

        return new BodyState(
                formatVersion,
                nextParts,
                markers,
                nextImplants,
                lastProcedureWorldTime,
                lastProcedurePlayTime,
                resources,
                graceTimers
        );
    }

    /** Copy with the given part records. */
    public BodyState withParts(Map<AnatomicaId, PartRecord> newParts) {
        return new BodyState(formatVersion, newParts, markers, implants, lastProcedureWorldTime, lastProcedurePlayTime,
                resources, graceTimers);
    }

    /** Copy with the given implant instances. */
    public BodyState withImplants(Map<UUID, ImplantInstanceRecord> newImplants) {
        return new BodyState(formatVersion, parts, markers, newImplants, lastProcedureWorldTime, lastProcedurePlayTime,
                resources, graceTimers);
    }

    /** Copy with {@code instance} replacing the installed instance of the same ID. */
    public BodyState withImplant(ImplantInstanceRecord instance) {
        if (!implants.containsKey(instance.instanceId())) {
            throw new IllegalArgumentException("Implant instance '" + instance.instanceId() + "' is not installed");
        }
        Map<UUID, ImplantInstanceRecord> next = new LinkedHashMap<>(implants);
        next.put(instance.instanceId(), instance);
        return withImplants(next);
    }

    /** Copy without stored source items, for client projections that never need them (Spec 15.1, 15.2). */
    public BodyState withoutStoredItems() {
        if (implants.values().stream().allMatch(i -> i.storedItem().isEmpty())) {
            return this;
        }
        Map<UUID, ImplantInstanceRecord> next = new LinkedHashMap<>();
        implants.forEach((id, inst) -> next.put(id, inst.withStoredItem(Optional.empty())));
        return withImplants(next);
    }

    /** Copy with the given pool resource records. */
    public BodyState withResources(Map<AnatomicaId, PoolResourceRecord> newResources) {
        return new BodyState(formatVersion, parts, markers, implants, lastProcedureWorldTime, lastProcedurePlayTime,
                newResources, graceTimers);
    }

    /** Copy with the given remaining vital grace ticks per lethal deficit rule. */
    public BodyState withGraceTimers(Map<AnatomicaId, Integer> newTimers) {
        return new BodyState(formatVersion, parts, markers, implants, lastProcedureWorldTime, lastProcedurePlayTime,
                resources, newTimers);
    }
}
