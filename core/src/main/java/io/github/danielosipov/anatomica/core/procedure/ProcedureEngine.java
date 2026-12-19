package io.github.danielosipov.anatomica.core.procedure;

import io.github.danielosipov.anatomica.core.body.MaturationRecord;
import io.github.danielosipov.anatomica.core.maturation.MaturationDefinition;
import io.github.danielosipov.anatomica.core.maturation.MaturationMath;
import io.github.danielosipov.anatomica.core.resource.ResourceContext;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceEnvironment;
import io.github.danielosipov.anatomica.core.resource.ResourceMath;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.body.SlotDefinition;
import io.github.danielosipov.anatomica.core.condition.Condition;
import io.github.danielosipov.anatomica.core.condition.ConditionContext;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantCarry;
import io.github.danielosipov.anatomica.core.deficit.VitalParts;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.procedure.ProcedureMessage.Severity;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Validates procedures by sequential virtual-body simulation and commits them atomically (Spec 5, 7.3).
 *
 * <p>Each step sees the body produced by earlier steps. After every applied step, extensions whose host slot
 * vanished or whose conditions no longer hold are cascade-removed (with a warning). Body-wide warnings are
 * computed against the final body. A step with an error is reported and skipped; simulation continues so all
 * errors surface at once.
 */
public final class ProcedureEngine {
    public static final String BODY_LOCKED = "body_locked";
    public static final String UNKNOWN_PART = "unknown_part";
    public static final String PART_NOT_REMOVABLE = "part_not_removable";
    public static final String PART_NOT_REPLACEABLE = "part_not_replaceable";
    public static final String PART_NOT_MISSING = "part_not_missing";
    public static final String PART_MISSING = "part_missing";
    public static final String WRONG_TARGET = "wrong_target";
    public static final String UNKNOWN_IMPLANT = "unknown_implant";
    public static final String NOT_A_REPLACEMENT = "not_a_replacement";
    public static final String NOT_AN_EXTENSION = "not_an_extension";
    public static final String SLOT_UNAVAILABLE = "slot_unavailable";
    public static final String SLOT_OCCUPIED = "slot_occupied";
    public static final String CATEGORY_MISMATCH = "category_mismatch";
    public static final String CONDITION_FAILED = "condition_failed";
    public static final String UNKNOWN_INSTANCE = "unknown_instance";
    public static final String INSTANCE_ID_COLLISION = "instance_id_collision";
    public static final String MARKER_ABSENT = "marker_absent";
    public static final String UNKNOWN_STEP_TYPE = "unknown_step_type";
    public static final String NESTED_CUSTOM_STEP = "nested_custom_step";
    public static final String UNDECLARED_INPUT = "undeclared_input";
    public static final String CASCADE_REMOVAL = "cascade_removal";
    public static final String FUNCTION_LOST = "function_lost";
    public static final String FATAL = "fatal";
    public static final String PERMANENT_ON_VITAL = "permanent_on_vital";
    public static final String UNKNOWN_MATURATION_COUNTER = "unknown_maturation_counter";
    public static final String MATURATION_NOT_READY = "maturation_not_ready";
    public static final String MATURATION_NOT_EXTRACTABLE = "maturation_not_extractable";
    public static final String RESOURCE_OVERFLOW = "resource_overflow";
    public static final String REASON_HOST_REMOVED = "host_removed";

    private final AnatomicaDataPack pack;
    private final Map<AnatomicaId, CustomStepExpander> stepTypes;

    public ProcedureEngine(AnatomicaDataPack pack) {
        this(pack, Map.of());
    }

    public ProcedureEngine(AnatomicaDataPack pack, Map<AnatomicaId, CustomStepExpander> stepTypes) {
        this.pack = Objects.requireNonNull(pack, "pack");
        this.stepTypes = Map.copyOf(stepTypes);
    }

    /** Simulates {@code plan} for a holder without free power or attributes. */
    public ProcedureResult validate(BodyState state, UUID ownerId, ProcedurePlan plan, boolean bodyLocked, BodyClock clock) {
        return validate(state, ownerId, plan, bodyLocked, clock, ResourceEnvironment.NONE);
    }

    /**
     * Simulates {@code plan} on {@code state} without side effects.
     *
     * @param environment the holder's side of resource math: pools are checkpointed and overflow is checked with it
     */
    public ProcedureResult validate(BodyState state, UUID ownerId, ProcedurePlan plan, boolean bodyLocked, BodyClock clock,
            ResourceEnvironment environment) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(clock, "clock");
        if (bodyLocked) {
            return new ProcedureResult(state, List.of(),
                    List.of(new ProcedureMessage(Severity.ERROR, BODY_LOCKED, ProcedureMessage.BODY_WIDE, List.of())));
        }
        return new Simulation(state, ownerId, clock, environment).run(plan);
    }

    /**
     * Re-validates and, only if error-free, returns the resulting body; otherwise returns {@code state} unchanged
     * with no emitted items.
     */
    public ProcedureResult commit(BodyState state, UUID ownerId, ProcedurePlan plan, boolean bodyLocked, BodyClock clock) {
        ProcedureResult simulated = validate(state, ownerId, plan, bodyLocked, clock);
        return simulated.ok() ? simulated : new ProcedureResult(state, List.of(), simulated.messages());
    }

    private final class Simulation {
        private final BodyState base;
        private final UUID ownerId;
        private final BodyClock clock;
        private final ResourceEnvironment environment;
        private final Map<AnatomicaId, PartRecord> parts;
        private final Map<AnatomicaId, String> markers;
        private final Map<UUID, ImplantInstanceRecord> implants;
        private final List<ItemPayload> emitted = new ArrayList<>();
        private final List<ProcedureMessage> messages = new ArrayList<>();
        private int stepIndex;

        Simulation(BodyState original, UUID ownerId, BodyClock clock, ResourceEnvironment environment) {
            // Pools are lazily resolved at the current rates: checkpoint them before any step changes the rates.
            BodyState base = ResourceMath.checkpoint(ResourceContext.of(pack, ownerId, original, environment),
                    clock.worldTime()).state();
            this.environment = environment;
            this.base = base;
            this.ownerId = ownerId;
            this.clock = clock;
            this.parts = new LinkedHashMap<>(base.parts());
            this.markers = new LinkedHashMap<>(base.markers());
            this.implants = new LinkedHashMap<>(base.implants());
        }

        ProcedureResult run(ProcedurePlan plan) {
            Set<AnatomicaId> functionsBefore = evaluate().functions();
            Set<AnatomicaId> vitalBefore = VitalParts.activeVitalRules(base, pack, ownerId);
            for (stepIndex = 0; stepIndex < plan.steps().size(); stepIndex++) {
                if (apply(plan.steps().get(stepIndex))) {
                    cascade();
                }
            }
            for (AnatomicaId fn : functionsBefore) {
                if (!evaluate().functions().contains(fn)) {
                    messages.add(new ProcedureMessage(Severity.WARNING, FUNCTION_LOST, ProcedureMessage.BODY_WIDE,
                            List.of(fn.toString())));
                }
            }
            BodyState result = snapshot(clock.worldTime(), clock.playTime());
            // Fatal: the final body activates a vital deficit rule (Spec 7.3, 9.1).
            for (AnatomicaId rule : VitalParts.activeVitalRules(result, pack, ownerId)) {
                if (!vitalBefore.contains(rule)) {
                    messages.add(new ProcedureMessage(Severity.WARNING, FATAL, ProcedureMessage.BODY_WIDE,
                            List.of(rule.toString())));
                }
            }
            warnOverflow(result);
            return new ProcedureResult(result, emitted, messages);
        }

        /** Soft-cap overflow is permitted but warned about, against the final body (Spec 7.3). */
        private void warnOverflow(BodyState result) {
            ResourceContext ctx = ResourceContext.of(pack, ownerId, result, environment);
            for (ResourceDefinition def : pack.resources().values()) {
                if (def instanceof ResourceDefinition.Allocation allocation) {
                    ResourceMath.AllocationStatus status = ResourceMath.allocation(allocation, ctx);
                    if (status.used() > status.max()) {
                        messages.add(new ProcedureMessage(Severity.WARNING, RESOURCE_OVERFLOW, ProcedureMessage.BODY_WIDE,
                                List.of(allocation.id().toString(), Double.toString(status.used()),
                                        Double.toString(status.max()), status.tier().orElse(""))));
                    }
                }
            }
        }

        /** Returns {@code true} if the step was applied. */
        private boolean apply(ProcedureStep step) {
            return switch (step) {
                case ProcedureStep.Install s -> installOrReplace(s.item(), s.part(), s.instanceId(), true);
                case ProcedureStep.Replace s -> installOrReplace(s.item(), s.part(), s.instanceId(), false);
                case ProcedureStep.Remove s -> remove(s.part());
                case ProcedureStep.AddExtension s -> addExtension(s);
                case ProcedureStep.RemoveExtension s -> removeExtension(s.target());
                case ProcedureStep.AddMarker s -> addMarker(s);
                case ProcedureStep.RemoveMarker s -> removeMarker(s);
                case ProcedureStep.ResetMaturation s -> resetMaturation(s);
                case ProcedureStep.Extract s -> extract(s);
                case ProcedureStep.Custom s -> custom(s);
            };
        }

        private Optional<ImplantInstanceRecord> resolve(InstanceRef ref) {
            return switch (ref) {
                case InstanceRef.ById byId -> Optional.ofNullable(implants.get(byId.instanceId()));
                case InstanceRef.BySlot bySlot -> implants.values().stream()
                        .filter(i -> i.slotAddress().equals(bySlot.slot().toString()))
                        .findFirst();
            };
        }

        private boolean resetMaturation(ProcedureStep.ResetMaturation step) {
            Optional<ImplantInstanceRecord> inst = resolve(step.target());
            if (inst.isEmpty()) {
                return error(UNKNOWN_INSTANCE, describe(step.target()));
            }
            Optional<MaturationDefinition> def = maturationOf(inst.get(), step.counter());
            if (def.isEmpty()) {
                return error(UNKNOWN_MATURATION_COUNTER, inst.get().implantId(), step.counter());
            }
            putMaturation(inst.get(), step.counter(), MaturationMath.reset(clock));
            return true;
        }

        private boolean extract(ProcedureStep.Extract step) {
            Optional<ImplantInstanceRecord> inst = resolve(step.target());
            if (inst.isEmpty()) {
                return error(UNKNOWN_INSTANCE, describe(step.target()));
            }
            Optional<MaturationDefinition> def = maturationOf(inst.get(), step.counter());
            if (def.isEmpty()) {
                return error(UNKNOWN_MATURATION_COUNTER, inst.get().implantId(), step.counter());
            }
            if (def.get().extract().isEmpty()) {
                return error(MATURATION_NOT_EXTRACTABLE, inst.get().implantId(), step.counter());
            }
            MaturationDefinition.Extract extract = def.get().extract().get();
            MaturationRecord record = MaturationMath.recordOf(inst.get(), step.counter());
            int stage = MaturationMath.stage(def.get(), MaturationMath.elapsed(def.get(), record, clock));
            if (stage < extract.minStage()) {
                return error(MATURATION_NOT_READY, inst.get().implantId(), step.counter(), stage, extract.minStage());
            }
            emitted.add(switch (extract.output()) {
                case MaturationDefinition.Output.Implant implant ->
                        new ItemPayload.Implant(implant.implantId(), inst.get().origin());
                case MaturationDefinition.Output.Item item -> new ItemPayload.Item(item.itemId(), item.count());
            });
            if (extract.reset()) {
                putMaturation(inst.get(), step.counter(), MaturationMath.reset(clock));
            }
            return true;
        }

        private Optional<MaturationDefinition> maturationOf(ImplantInstanceRecord inst, String counter) {
            return pack.implant(inst).map(d -> d.maturation().get(counter));
        }

        private void putMaturation(ImplantInstanceRecord inst, String counter, MaturationRecord record) {
            Map<String, MaturationRecord> next = new LinkedHashMap<>(inst.maturation());
            next.put(counter, record);
            implants.put(inst.instanceId(), inst.withMaturation(next));
        }

        /** Expands a custom step and applies its built-in steps; all messages carry the custom step's index. */
        private boolean custom(ProcedureStep.Custom step) {
            CustomStepExpander expander = stepTypes.get(step.type());
            if (expander == null) {
                return error(UNKNOWN_STEP_TYPE, step.type());
            }
            CustomStepExpander.Expansion expansion = expander.expand(step.params(), evaluate(),
                    snapshot(base.lastProcedureWorldTime(), base.lastProcedurePlayTime()), step.inputs());
            if (expansion.rejection().isPresent()) {
                CustomStepExpander.Rejection rejection = expansion.rejection().get();
                return error(rejection.code(), rejection.args().toArray());
            }
            List<ItemPayload> undeclared = new ArrayList<>(step.inputs());
            for (ProcedureStep sub : expansion.steps()) {
                if (sub instanceof ProcedureStep.Custom) {
                    return error(NESTED_CUSTOM_STEP, step.type());
                }
                Optional<ItemPayload> used = inputOf(sub);
                if (used.isPresent() && !undeclared.remove(used.get())) {
                    return error(UNDECLARED_INPUT, step.type(), used.get());
                }
            }
            boolean applied = true;
            for (ProcedureStep sub : expansion.steps()) {
                if (apply(sub)) {
                    cascade();
                } else {
                    applied = false;
                }
            }
            return applied;
        }

        private static Optional<ItemPayload> inputOf(ProcedureStep step) {
            return switch (step) {
                case ProcedureStep.Install s -> Optional.of(s.item());
                case ProcedureStep.Replace s -> Optional.of(s.item());
                case ProcedureStep.AddExtension s -> Optional.of(s.item());
                default -> Optional.empty();
            };
        }

        private boolean installOrReplace(ItemPayload item, AnatomicaId partId, UUID instanceId, boolean install) {
            Optional<PartDefinition> def = pack.schema().part(partId);
            if (def.isEmpty()) {
                return error(UNKNOWN_PART, partId);
            }
            PartRecord current = part(partId);
            if (install && current.state() != CorePartState.MISSING) {
                return error(PART_NOT_MISSING, partId);
            }
            if (!install && !def.get().replaceable()) {
                return error(PART_NOT_REPLACEABLE, partId);
            }
            if (!install && current.state() == CorePartState.MISSING) {
                return error(PART_MISSING, partId);
            }

            switch (item) {
                case ItemPayload.Item plain -> {
                    return error(NOT_A_REPLACEMENT, plain.itemId());
                }
                case ItemPayload.NaturalPart natural -> {
                    if (!natural.partId().equals(partId)) {
                        return error(WRONG_TARGET, natural.partId(), partId);
                    }
                    if (!install) {
                        detachPart(partId, current);
                    }
                    putPart(partId, new PartRecord(CorePartState.NATURAL, natural.origin(), Optional.empty(), current.markers()));
                    return true;
                }
                case ItemPayload.Implant implant -> {
                    if (implants.containsKey(instanceId)) {
                        return error(INSTANCE_ID_COLLISION, instanceId);
                    }
                    Optional<ImplantDefinition> implantDef = pack.implant(implant.implantId(), implant.variant());
                    if (implantDef.isEmpty()) {
                        return error(UNKNOWN_IMPLANT, implant.implantId());
                    }
                    if (implantDef.get().kind() != ImplantKind.REPLACEMENT) {
                        return error(NOT_A_REPLACEMENT, implant.implantId());
                    }
                    if (install && !def.get().replaceable()) {
                        return error(PART_NOT_REPLACEABLE, partId);
                    }
                    if (!implantDef.get().targets().contains(partId)) {
                        return error(WRONG_TARGET, implant.implantId(), partId);
                    }
                    if (!conditionHolds(implantDef.get(), implant.origin(), evaluate(), activeInstances(evaluate()))) {
                        return false;
                    }
                    if (!install) {
                        detachPart(partId, current);
                    }
                    implants.put(instanceId, newInstance(instanceId, implant, ImplantKind.REPLACEMENT,
                            new SlotAddress.PartTarget(partId)));
                    putPart(partId, new PartRecord(CorePartState.REPLACED, OriginRecord.SELF, Optional.of(instanceId),
                            current.markers()));
                    return true;
                }
            }
        }

        private boolean remove(AnatomicaId partId) {
            Optional<PartDefinition> def = pack.schema().part(partId);
            if (def.isEmpty()) {
                return error(UNKNOWN_PART, partId);
            }
            if (!def.get().removable()) {
                return error(PART_NOT_REMOVABLE, partId);
            }
            PartRecord current = part(partId);
            if (current.state() == CorePartState.MISSING) {
                return error(PART_MISSING, partId);
            }
            detachPart(partId, current);
            putPart(partId, new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), current.markers()));
            return true;
        }

        /** Emits what currently occupies {@code partId} and drops its replacement instance. */
        private void detachPart(AnatomicaId partId, PartRecord current) {
            Optional<ImplantInstanceRecord> replacement = current.replacementInstanceId().map(implants::get);
            if (current.state() == CorePartState.REPLACED && replacement.isPresent()) {
                implants.remove(replacement.get().instanceId());
                emit(replacement.get());
            } else {
                emitted.add(new ItemPayload.NaturalPart(partId, current.origin()));
            }
        }

        private boolean addExtension(ProcedureStep.AddExtension step) {
            ItemPayload.Implant implant = step.item();
            if (implants.containsKey(step.instanceId())) {
                return error(INSTANCE_ID_COLLISION, step.instanceId());
            }
            Optional<ImplantDefinition> def = pack.implant(implant.implantId(), implant.variant());
            if (def.isEmpty()) {
                return error(UNKNOWN_IMPLANT, implant.implantId());
            }
            if (def.get().kind() != ImplantKind.EXTENSION) {
                return error(NOT_AN_EXTENSION, implant.implantId());
            }
            EvaluatedBody body = evaluate();
            SlotDefinition slot = body.availableSlots().get(step.slot());
            if (slot == null) {
                return error(SLOT_UNAVAILABLE, step.slot());
            }
            if (body.occupiedSlots().contains(step.slot())) {
                return error(SLOT_OCCUPIED, step.slot());
            }
            if (!def.get().fits(slot.category())) {
                return error(CATEGORY_MISMATCH, implant.implantId(), slot.category().map(Object::toString).orElse(""));
            }
            if (!conditionHolds(def.get(), implant.origin(), body, activeInstances(body))) {
                return false;
            }
            implants.put(step.instanceId(), newInstance(step.instanceId(), implant, ImplantKind.EXTENSION, step.slot()));
            return true;
        }

        private boolean removeExtension(InstanceRef ref) {
            Optional<ImplantInstanceRecord> target = resolve(ref);
            if (target.isEmpty() || target.get().kind() != ImplantKind.EXTENSION) {
                return error(UNKNOWN_INSTANCE, describe(ref));
            }
            implants.remove(target.get().instanceId());
            emit(target.get());
            return true;
        }

        private boolean addMarker(ProcedureStep.AddMarker step) {
            if (step.part().isEmpty()) {
                markers.put(step.marker(), step.payload());
                return true;
            }
            AnatomicaId partId = step.part().get();
            if (pack.schema().part(partId).isEmpty()) {
                return error(UNKNOWN_PART, partId);
            }
            if (step.marker().equals(CoreIds.PERMANENT_MARKER) && VitalParts.parts(pack).contains(partId)) {
                return error(PERMANENT_ON_VITAL, partId);
            }
            PartRecord current = part(partId);
            Map<AnatomicaId, String> partMarkers = new LinkedHashMap<>(current.markers());
            partMarkers.put(step.marker(), step.payload());
            putPart(partId, new PartRecord(current.state(), current.origin(), current.replacementInstanceId(), partMarkers));
            return true;
        }

        private boolean removeMarker(ProcedureStep.RemoveMarker step) {
            if (step.part().isEmpty()) {
                if (markers.remove(step.marker()) == null) {
                    return error(MARKER_ABSENT, step.marker());
                }
                return true;
            }
            AnatomicaId partId = step.part().get();
            if (pack.schema().part(partId).isEmpty()) {
                return error(UNKNOWN_PART, partId);
            }
            PartRecord current = part(partId);
            if (!current.markers().containsKey(step.marker())) {
                return error(MARKER_ABSENT, step.marker(), partId);
            }
            Map<AnatomicaId, String> partMarkers = new LinkedHashMap<>(current.markers());
            partMarkers.remove(step.marker());
            putPart(partId, new PartRecord(current.state(), current.origin(), current.replacementInstanceId(), partMarkers));
            return true;
        }

        /** Removes known extensions that lost their slot or whose conditions fail, until stable. */
        private void cascade() {
            boolean changed = true;
            while (changed) {
                changed = false;
                EvaluatedBody body = evaluate();
                for (ImplantInstanceRecord inst : List.copyOf(implants.values())) {
                    Optional<ImplantDefinition> def = pack.implant(inst);
                    if (inst.kind() != ImplantKind.EXTENSION || def.isEmpty()) {
                        continue;
                    }
                    String reason = null;
                    if (!body.activeInstanceIds().contains(inst.instanceId())) {
                        reason = REASON_HOST_REMOVED;
                    } else if (def.get().condition().isPresent()) {
                        implants.remove(inst.instanceId());
                        EvaluatedBody without = evaluate();
                        boolean holds = def.get().condition().get().test(context(def.get(), inst.origin(), without,
                                activeInstances(without)));
                        implants.put(inst.instanceId(), inst);
                        if (!holds) {
                            reason = CONDITION_FAILED;
                        }
                    }
                    if (reason != null) {
                        implants.remove(inst.instanceId());
                        emit(inst);
                        messages.add(new ProcedureMessage(Severity.WARNING, CASCADE_REMOVAL, stepIndex,
                                List.of(inst.instanceId().toString(), inst.implantId().toString(), reason)));
                        changed = true;
                        break;
                    }
                }
            }
        }

        private boolean conditionHolds(
                ImplantDefinition def,
                Optional<OriginRecord> origin,
                EvaluatedBody body,
                List<ImplantInstanceRecord> installed
        ) {
            Optional<Condition> condition = def.condition();
            if (condition.isEmpty() || condition.get().test(context(def, origin, body, installed))) {
                return true;
            }
            return error(CONDITION_FAILED, def.id(), condition.get().typeId());
        }

        private ConditionContext context(
                ImplantDefinition def,
                Optional<OriginRecord> origin,
                EvaluatedBody body,
                List<ImplantInstanceRecord> installed
        ) {
            return new ConditionContext(body, installed, pack::tagsOf, Optional.of(def.id()), origin,
                    new ConditionContext.Time(clock, base.lastProcedureWorldTime(), base.lastProcedurePlayTime()));
        }

        private List<ImplantInstanceRecord> activeInstances(EvaluatedBody body) {
            List<ImplantInstanceRecord> out = new ArrayList<>();
            for (ImplantInstanceRecord inst : implants.values()) {
                if (body.activeInstanceIds().contains(inst.instanceId())) {
                    out.add(inst);
                }
            }
            return out;
        }

        /**
         * A new instance from {@code implant}: its source item is kept, and the state it carries is restored
         * (Spec 15.1).
         */
        private ImplantInstanceRecord newInstance(UUID id, ItemPayload.Implant implant, ImplantKind kind, SlotAddress addr) {
            Map<String, MaturationRecord> maturation = new LinkedHashMap<>();
            pack.implant(implant.implantId(), implant.variant()).ifPresent(def ->
                    def.maturation().keySet().forEach(counter -> maturation.put(counter, MaturationMath.seed(clock))));
            ImplantInstanceRecord fresh = ImplantInstanceRecord.builder(id, implant.implantId(), kind, addr.toString())
                    .origin(implant.origin())
                    .installedWorldTime(clock.worldTime())
                    .installedPlayTime(clock.playTime())
                    .maturation(maturation)
                    .storedItem(implant.item())
                    .variant(implant.variant())
                    .build();
            return implant.carry().applyTo(fresh, clock);
        }

        /** Emits a leaving instance with its source item and the state it carries. */
        private void emit(ImplantInstanceRecord inst) {
            emitted.add(new ItemPayload.Implant(inst.implantId(), inst.variant(), inst.origin(), inst.storedItem(),
                    ImplantCarry.capture(inst, pack, clock)));
        }

        private PartRecord part(AnatomicaId partId) {
            return parts.getOrDefault(partId, PartRecord.DEFAULT_NATURAL);
        }

        private void putPart(AnatomicaId partId, PartRecord record) {
            if (record.isDefaultNatural()) {
                parts.remove(partId);
            } else {
                parts.put(partId, record);
            }
        }

        private EvaluatedBody evaluate() {
            return BodyEvaluator.evaluate(snapshot(base.lastProcedureWorldTime(), base.lastProcedurePlayTime()), pack, ownerId);
        }

        private BodyState snapshot(long worldTime, long playTime) {
            return new BodyState(base.formatVersion(), parts, markers, implants, worldTime, playTime,
                    base.resources(), base.graceTimers());
        }

        private boolean error(String code, Object... args) {
            List<String> rendered = new ArrayList<>(args.length);
            for (Object arg : args) {
                rendered.add(String.valueOf(arg));
            }
            messages.add(new ProcedureMessage(Severity.ERROR, code, stepIndex, rendered));
            return false;
        }

        private String describe(InstanceRef ref) {
            return switch (ref) {
                case InstanceRef.ById byId -> byId.instanceId().toString();
                case InstanceRef.BySlot bySlot -> bySlot.slot().toString();
            };
        }
    }
}
