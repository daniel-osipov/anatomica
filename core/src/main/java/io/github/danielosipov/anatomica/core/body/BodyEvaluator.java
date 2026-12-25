package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.deficit.DeficitDefinition;
import io.github.danielosipov.anatomica.core.deficit.DeficitEvaluator;
import io.github.danielosipov.anatomica.core.deficit.DeficitProfile;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-Java evaluator computing active functions, deficit rules, resilience fallbacks, and public appearance.
 */
public final class BodyEvaluator {

    private BodyEvaluator() {}

    /**
     * Evaluates {@code state} treating {@code knownImplantIds} as known implants without definitions
     * (no provided slots or functions; replacements inherit default functions).
     */
    public static EvaluatedBody evaluate(
            BodyState state,
            BodySchema schema,
            UUID ownerId,
            Set<AnatomicaId> knownImplantIds
    ) {
        Objects.requireNonNull(knownImplantIds, "knownImplantIds");
        return evaluate(state, schema, ownerId, knownImplantIds::contains, inst -> Optional.empty(),
                AnatomicaDataPack.builtInDefault().deficits());
    }

    /**
     * Evaluates {@code state} against everything {@code pack} loaded: schema, implants, and deficit rules
     * (Spec 4.4, 5, 9.1).
     */
    public static EvaluatedBody evaluate(BodyState state, AnatomicaDataPack pack, UUID ownerId) {
        Objects.requireNonNull(pack, "pack");
        Map<AnatomicaId, ImplantDefinition> implants = pack.implants();
        return evaluate(state, pack.schema(), ownerId, implants::containsKey, pack::implant, pack.deficits());
    }

    private static EvaluatedBody evaluate(
            BodyState state,
            BodySchema schema,
            UUID ownerId,
            Predicate<AnatomicaId> known,
            Function<ImplantInstanceRecord, Optional<ImplantDefinition>> definitions,
            Map<AnatomicaId, DeficitDefinition> deficitRules
    ) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(ownerId, "ownerId");

        Set<AnatomicaId> knownImplantIds = new LinkedHashSet<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            if (known.test(inst.implantId())) {
                knownImplantIds.add(inst.implantId());
            }
        }

        Map<AnatomicaId, EvaluatedPart> evaluatedParts = new LinkedHashMap<>();
        Set<AnatomicaId> activeFunctions = new LinkedHashSet<>();
        Map<AnatomicaId, VisiblePartAppearance> visibleParts = new LinkedHashMap<>();
        Map<SlotAddress, SlotDefinition> slots = new LinkedHashMap<>();
        Set<UUID> active = new LinkedHashSet<>();
        Set<UUID> disabled = new LinkedHashSet<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            if (inst.inactive()) {
                disabled.add(inst.instanceId());
            }
        }

        for (PartDefinition def : schema.parts().values()) {
            PartRecord raw = state.parts().getOrDefault(def.id(), PartRecord.DEFAULT_NATURAL);
            EvaluatedPart resolved = resolvePart(def, raw, state.implants(), knownImplantIds);
            evaluatedParts.put(def.id(), resolved);

            if (resolved.state() == CorePartState.NATURAL) {
                activeFunctions.addAll(def.defaultFunctions());
                def.slots().forEach((slotId, slot) -> slots.put(new SlotAddress.PartSlot(def.id(), slotId), slot));
            } else if (resolved.state() == CorePartState.REPLACED) {
                UUID instanceId = resolved.replacementInstanceId().orElseThrow();
                Optional<ImplantDefinition> implant = definitions.apply(state.implants().get(instanceId));
                boolean effective = !disabled.contains(instanceId);
                if (effective && implant.map(ImplantDefinition::inheritFunctions).orElse(true)) {
                    activeFunctions.addAll(def.defaultFunctions());
                }
                implant.ifPresent(d -> provide(d, instanceId, effective, activeFunctions, slots));
                active.add(instanceId);
            }

            if (def.visible()) {
                visibleParts.put(
                        def.id(),
                        new VisiblePartAppearance(
                                resolved.state(),
                                resolved.origin().orElse(OriginRecord.SELF),
                                resolved.replacementId(),
                                resolved.replacementInstanceId().flatMap(id -> state.implants().get(id).variant())
                        )
                );
            }
        }

        // Extensions attach only to slots that exist; implant-provided slots chain, so iterate to a fixpoint.
        Set<SlotAddress> occupied = new LinkedHashSet<>();
        List<ImplantInstanceRecord> pending = new ArrayList<>();
        boolean hasExtensions = false;
        for (ImplantInstanceRecord inst : state.implants().values()) {
            if (inst.kind() != ImplantKind.EXTENSION) {
                continue;
            }
            parseAddress(inst).ifPresent(occupied::add);
            if (knownImplantIds.contains(inst.implantId())) {
                hasExtensions = true;
                pending.add(inst);
            }
        }
        boolean progressed = true;
        while (progressed) {
            progressed = false;
            for (var it = pending.iterator(); it.hasNext(); ) {
                ImplantInstanceRecord inst = it.next();
                Optional<SlotAddress> addr = parseAddress(inst);
                if (addr.isPresent() && slots.containsKey(addr.get())) {
                    it.remove();
                    active.add(inst.instanceId());
                    definitions.apply(inst).ifPresent(
                            d -> provide(d, inst.instanceId(), !inst.inactive(), activeFunctions, slots));
                    progressed = true;
                }
            }
        }

        EvaluatedBody withoutDeficits = new EvaluatedBody(ownerId, evaluatedParts, activeFunctions, Set.of(),
                state.markers().keySet(), hasExtensions, new BodyAppearance(visibleParts, false), slots, occupied, active,
                disabled);
        List<ImplantInstanceRecord> installed = new ArrayList<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            if (knownImplantIds.contains(inst.implantId())) {
                installed.add(inst);
            }
        }
        Set<AnatomicaId> deficits = DeficitEvaluator.active(deficitRules, withoutDeficits, installed,
                inst -> definitions.apply(inst).map(ImplantDefinition::tags).orElse(Set.of()));
        boolean legless = DeficitProfile.of(deficitRules, deficits).legless();

        return new EvaluatedBody(
                ownerId,
                evaluatedParts,
                activeFunctions,
                deficits,
                state.markers().keySet(),
                hasExtensions,
                new BodyAppearance(visibleParts, legless, visibleImplants(state, schema, active, definitions),
                        !activeFunctions.contains(CoreIds.INTEGUMENT), legless),
                slots,
                occupied,
                active,
                disabled
        );
    }

    /** Active implants with a {@code visual} block, in install order (Spec 11.3, 15.2). */
    private static List<VisibleImplantAppearance> visibleImplants(BodyState state, BodySchema schema, Set<UUID> active,
            Function<ImplantInstanceRecord, Optional<ImplantDefinition>> definitions) {
        List<VisibleImplantAppearance> out = new ArrayList<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            if (!active.contains(inst.instanceId())
                    || definitions.apply(inst).flatMap(ImplantDefinition::visual).isEmpty()) {
                continue;
            }
            Optional<BodySpot> spot = bodySpot(inst, state.implants());
            if (spot.isEmpty()) {
                continue;
            }
            Optional<String> slotId = switch (parseAddress(inst).orElseThrow()) {
                case SlotAddress.PartTarget ignored -> Optional.empty();
                case SlotAddress.PartSlot slot -> Optional.of(slot.slotId());
                case SlotAddress.ImplantSlot slot -> Optional.of(slot.slotId());
            };
            out.add(new VisibleImplantAppearance(inst.implantId(), inst.variant(), spot.get().partId(), slotId,
                    spot.get().side(schema), inst.inactive()));
        }
        return out;
    }

    /** Where an implant finally sits on the body: a part, or a slot of that part. */
    private record BodySpot(AnatomicaId partId, Optional<String> slotId) {
        BodySide side(BodySchema schema) {
            return schema.part(partId).map(part -> part.sideOf(slotId)).orElse(BodySide.NONE);
        }
    }

    /** The body part {@code inst} finally sits on, following slots of other implants; empty if it is detached. */
    public static Optional<AnatomicaId> hostPart(ImplantInstanceRecord inst, Map<UUID, ImplantInstanceRecord> implants) {
        return bodySpot(inst, implants).map(BodySpot::partId);
    }

    /**
     * The side of the body slot {@code inst} finally sits in, following slots of other implants, or else of the part. A slot
     * of an implant names no side, and its ID may well be that of a slot of the part.
     */
    public static BodySide side(ImplantInstanceRecord inst, BodySchema schema, Map<UUID, ImplantInstanceRecord> implants) {
        return bodySpot(inst, implants).map(spot -> spot.side(schema)).orElse(BodySide.NONE);
    }

    /** Follows implant-provided slots down to the body (cycle-safe); empty if {@code inst} is detached. */
    private static Optional<BodySpot> bodySpot(ImplantInstanceRecord inst, Map<UUID, ImplantInstanceRecord> implants) {
        Optional<SlotAddress> current = parseAddress(inst);
        for (int hops = 0; hops <= implants.size() && current.isPresent(); hops++) {
            switch (current.get()) {
                case SlotAddress.PartTarget target -> {
                    return Optional.of(new BodySpot(target.partId(), Optional.empty()));
                }
                case SlotAddress.PartSlot slot -> {
                    return Optional.of(new BodySpot(slot.partId(), Optional.of(slot.slotId())));
                }
                case SlotAddress.ImplantSlot slot -> current =
                        Optional.ofNullable(implants.get(slot.hostInstanceId())).flatMap(BodyEvaluator::parseAddress);
            }
        }
        return Optional.empty();
    }

    /** Inactive implants keep their provided slots (still physical hardware) but provide no functions (Spec 8.4). */
    private static void provide(
            ImplantDefinition def,
            UUID instanceId,
            boolean effective,
            Set<AnatomicaId> functions,
            Map<SlotAddress, SlotDefinition> slots
    ) {
        if (effective) {
            functions.addAll(def.providedFunctions());
        }
        def.providedSlots().forEach((slotId, slot) -> slots.put(new SlotAddress.ImplantSlot(instanceId, slotId), slot));
    }

    private static Optional<SlotAddress> parseAddress(ImplantInstanceRecord inst) {
        try {
            return Optional.of(SlotAddress.parse(inst.slotAddress()));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private static EvaluatedPart resolvePart(
            PartDefinition def,
            PartRecord raw,
            Map<UUID, ImplantInstanceRecord> implants,
            Set<AnatomicaId> knownImplantIds
    ) {
        Set<AnatomicaId> partMarkers = raw.markers().keySet();

        if (raw.state() == CorePartState.MISSING) {
            return new EvaluatedPart(
                    def.id(),
                    CorePartState.MISSING,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    partMarkers
            );
        }

        if (raw.state() == CorePartState.REPLACED) {
            ImplantInstanceRecord inst = raw.replacementInstanceId().map(implants::get).orElse(null);
            // Spec 15.1: unknown replacement implants evaluate as natural parts without mutating storage.
            if (inst == null || !knownImplantIds.contains(inst.implantId())) {
                return new EvaluatedPart(
                        def.id(),
                        CorePartState.NATURAL,
                        Optional.of(OriginRecord.SELF),
                        Optional.empty(),
                        Optional.empty(),
                        partMarkers
                );
            }
            return new EvaluatedPart(
                    def.id(),
                    CorePartState.REPLACED,
                    inst.origin().isPresent() ? inst.origin() : Optional.of(OriginRecord.SELF),
                    Optional.of(inst.implantId()),
                    Optional.of(inst.instanceId()),
                    partMarkers
            );
        }

        return new EvaluatedPart(
                def.id(),
                CorePartState.NATURAL,
                Optional.of(raw.origin()),
                Optional.empty(),
                Optional.empty(),
                partMarkers
        );
    }
}
