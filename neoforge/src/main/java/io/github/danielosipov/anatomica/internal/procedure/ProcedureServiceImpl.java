package io.github.danielosipov.anatomica.internal.procedure;

import io.github.danielosipov.anatomica.api.decay.FreshnessApi;
import io.github.danielosipov.anatomica.api.procedure.ComplicationOutcome;
import io.github.danielosipov.anatomica.api.procedure.InstantProcedure;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureCause;
import io.github.danielosipov.anatomica.api.procedure.ProcedureEvent;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSource;
import io.github.danielosipov.anatomica.api.procedure.ProcedureOutcome;
import io.github.danielosipov.anatomica.api.procedure.ProcedureOutcome.Status;
import io.github.danielosipov.anatomica.api.procedure.ProcedureRejectedException;
import io.github.danielosipov.anatomica.api.procedure.ProcedureRejectedException.Reason;
import io.github.danielosipov.anatomica.api.procedure.ProcedureService;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.RunningProcedure;
import io.github.danielosipov.anatomica.api.procedure.TotemInfo;
import io.github.danielosipov.anatomica.api.procedure.TotemMode;
import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.api.procedure.WarningCodes;
import io.github.danielosipov.anatomica.api.procedure.WarningPolicy;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import io.github.danielosipov.anatomica.core.procedure.ProcedureEngine;
import io.github.danielosipov.anatomica.core.procedure.ProcedureMessage;
import io.github.danielosipov.anatomica.core.procedure.ProcedurePlan;
import io.github.danielosipov.anatomica.core.procedure.ProcedureResult;
import io.github.danielosipov.anatomica.core.procedure.RunningProcedures;
import io.github.danielosipov.anatomica.core.resource.ResourceEnvironment;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.content.BodyItems;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import io.github.danielosipov.anatomica.internal.death.DeathEvents;
import io.github.danielosipov.anatomica.internal.runtime.EffectHookDispatcher;
import io.github.danielosipov.anatomica.internal.runtime.ResourceEnvironments;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeClocks;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Server-side {@link ProcedureService}: converts API procedures into core plans, runs the core engine,
 * fires lifecycle events, and commits through {@code BodyRuntime}.
 */
public final class ProcedureServiceImpl implements ProcedureService {
    public static final ProcedureServiceImpl INSTANCE = new ProcedureServiceImpl();

    public static final String NO_BODY = "no_body";
    public static final String INVALID_ITEM = "invalid_item";
    public static final String SOURCE_MISSING_ITEM = "source_missing_item";
    public static final String PART_SPOILED = "part_spoiled";
    /** The patient entity was removed (e.g. replaced on leaving the End) or waits for its respawn. */
    public static final String PATIENT_UNAVAILABLE = "patient_unavailable";
    public static final ResourceKey<DamageType> SURGICAL_COMPLICATION = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "surgical_complication"));
    private static final String KEY_PREFIX = "anatomica.procedure.";

    /** Instant procedures: the steps carry their items and nothing is taken. */
    public static final ProcedureItemSource CREATIVE_SOURCE = new ProcedureItemSource() {
        @Override
        public boolean has(ItemStack expected) {
            return true;
        }

        @Override
        public void take(ItemStack expected) {
        }
    };

    private final RunningProcedures<Running> registry = new RunningProcedures<>();

    private ProcedureServiceImpl() {}

    @Override
    public ValidationResult validate(Procedure procedure) {
        return evaluate(procedure, false).result();
    }

    @Override
    public RunningProcedure start(Procedure procedure, Collection<ValidationMessage> acknowledgedWarnings) {
        Objects.requireNonNull(acknowledgedWarnings, "acknowledgedWarnings");
        Evaluation eval = evaluate(procedure, false);
        if (!eval.result().isValid()) {
            throw new ProcedureRejectedException(isBusy(eval.result()) ? Reason.BUSY : Reason.INVALID, "Procedure has errors",
                    eval.result());
        }
        for (ValidationMessage warning : eval.result().warnings()) {
            if (acknowledgedWarnings.stream().noneMatch(ack -> sameMessage(ack, warning))) {
                throw new ProcedureRejectedException(Reason.UNACKNOWLEDGED_WARNING,
                        "Unacknowledged warning '" + warning.code() + "'", eval.result());
            }
        }
        return begin(procedure, eval);
    }

    /** Starts a procedure whose evaluation the caller has accepted. */
    private Running begin(Procedure procedure, Evaluation eval) {
        Patient patient = eval.patient().orElseThrow();
        Running run = new Running(UUID.randomUUID(), procedure, patient);
        if (!registry.tryStart(run.id, patient.entity().getUUID(), procedure.surgeon().map(Entity::getUUID), run)) {
            throw new ProcedureRejectedException(Reason.BUSY, "Body is locked by a running procedure", eval.result());
        }
        if (NeoForge.EVENT_BUS.post(new ProcedureEvent.Start(procedure)).isCanceled()) {
            run.end();
            throw new ProcedureRejectedException(Reason.CANCELLED, "Procedure start was cancelled", eval.result());
        }
        if (!run.active) {
            // A Start listener already ended it (e.g. the patient died); nothing was locked yet.
            throw new ProcedureRejectedException(Reason.CANCELLED, "Procedure was aborted while starting",
                    eval.result());
        }
        try {
            procedure.source().lock();
        } catch (RuntimeException ex) {
            run.end();
            throw ex;
        }
        run.sourceLocked = true;
        return run;
    }

    @Override
    public InstantProcedure applyInstant(Entity holder, List<ProcedureStep> steps, ProcedureItemSink sink,
            ProcedureCause cause) {
        Procedure procedure = Procedure.builder(holder).source(CREATIVE_SOURCE).sink(sink).steps(steps).cause(cause)
                .build();
        return new Instant(procedure, validate(procedure));
    }

    @Override
    public ProcedureOutcome perform(Procedure procedure, WarningPolicy warnings) {
        Objects.requireNonNull(warnings, "warnings");
        Evaluation eval = evaluate(procedure, false);
        if (!warnings.accepts(eval.result())) {
            return refused(eval.result());
        }
        Running run;
        try {
            run = begin(procedure, eval);
        } catch (ProcedureRejectedException rejected) {
            return rejected.reason() == Reason.BUSY
                    ? notApplied(Status.BUSY, rejected.result(), "anatomica.procedure.error." + ProcedureEngine.BODY_LOCKED)
                    : notApplied(Status.CANCELLED, rejected.result(), "anatomica.procedure.cancelled");
        }
        return run.complete(warnings);
    }

    /** The outcome for a result that a policy did not accept: it has errors, or else a fatal warning. */
    private static ProcedureOutcome refused(ValidationResult result) {
        Status status = isBusy(result) ? Status.BUSY : result.isValid() ? Status.FATAL : Status.INVALID;
        Component problem = result.messages().stream().filter(message -> switch (status) {
            case BUSY -> message.code().equals(ProcedureEngine.BODY_LOCKED);
            case FATAL -> message.code().equals(WarningCodes.FATAL);
            default -> message.isError();
        }).findFirst().orElseThrow().text();
        return new ProcedureOutcome(status, result, Optional.of(problem));
    }

    private static ProcedureOutcome notApplied(Status status, ValidationResult result, String key) {
        return new ProcedureOutcome(status, result, Optional.of(Component.translatable(key)));
    }

    private static boolean isBusy(ValidationResult result) {
        return result.errors().stream().anyMatch(error -> error.code().equals(ProcedureEngine.BODY_LOCKED));
    }

    @Override
    public Procedure.Builder onSelf(Player player) {
        return Procedure.builder(player).surgeon(player).source(inventorySource(player)).sink(inventorySink(player));
    }

    /** Running procedures {@code holder} takes part in, as patient or surgeon, in start order. */
    public List<RunningProcedure> runningFor(UUID holder) {
        return registry.involving(holder).stream().<RunningProcedure>map(RunningProcedures.Involvement::procedure).toList();
    }

    /** Aborts every procedure {@code holder} takes part in with the reason matching its role. */
    void abortInvolving(UUID holder, ProcedureEvent.Abort.Reason asPatient, ProcedureEvent.Abort.Reason asSurgeon) {
        abortEach(registry.involving(holder).stream().map(RunningProcedures.Involvement::procedure).toList(),
                run -> run.patient.entity().getUUID().equals(holder) ? asPatient : asSurgeon);
    }

    /** Aborts only procedures on {@code patient}; a dying surgeon does not end them. */
    public void abortForPatient(UUID patient, ProcedureEvent.Abort.Reason reason) {
        abortEach(registry.involving(patient).stream().filter(i -> i.role() == RunningProcedures.Role.PATIENT)
                .map(RunningProcedures.Involvement::procedure).toList(), run -> reason);
    }

    void abortAll(ProcedureEvent.Abort.Reason reason) {
        abortEach(registry.all(), run -> reason);
    }

    /**
     * Aborts every procedure even if one fails (aborting one that an Abort listener already ended is a no-op). The
     * first failure is rethrown afterwards with the rest suppressed.
     */
    private static void abortEach(List<Running> runs, Function<Running, ProcedureEvent.Abort.Reason> reason) {
        FirstFailure failures = new FirstFailure();
        runs.forEach(run -> failures.attempt(() -> run.abort(reason.apply(run))));
        failures.rethrow();
    }

    /**
     * Decides a Totem triggered by a surgical complication on {@code patient}: returns {@code false} if the Totem
     * must not save the patient ({@link TotemMode#NO_EFFECT}).
     */
    boolean onTotem(UUID patient) {
        for (RunningProcedures.Involvement<Running> involvement : registry.involving(patient)) {
            Running run = involvement.procedure();
            if (involvement.role() == RunningProcedures.Role.PATIENT && run.complicating) {
                TotemMode mode = totemMode(run.procedure);
                run.totemOutcome = switch (mode) {
                    case GUARANTEED_SUCCESS -> ComplicationOutcome.TOTEM_SUCCESS;
                    case SURVIVE_ONLY -> ComplicationOutcome.TOTEM_SURVIVED;
                    case CUSTOM_HANDLING -> ComplicationOutcome.TOTEM_CUSTOM;
                    case NO_EFFECT -> null;
                };
                return mode != TotemMode.NO_EFFECT;
            }
        }
        return true;
    }

    private static TotemMode totemMode(Procedure procedure) {
        TotemMode fallback = TotemMode.valueOf(AnatomicaRuntime.body().serverDataPack().model(ModelSections.PROCEDURE).defaultTotemMode().name());
        return NeoForge.EVENT_BUS.post(new ProcedureEvent.Totem(procedure, fallback)).mode();
    }

    @Override
    public ProcedureItemSource inventorySource(Player player) {
        Objects.requireNonNull(player, "player");
        return new ProcedureItemSource() {
            @Override
            public boolean has(ItemStack expected) {
                int available = 0;
                var inv = player.getInventory();
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    ItemStack stack = inv.getItem(i);
                    if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, expected)) {
                        available += stack.getCount();
                    }
                }
                return available >= expected.getCount();
            }

            @Override
            public void take(ItemStack expected) {
                int remaining = expected.getCount();
                var inv = player.getInventory();
                for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
                    ItemStack stack = inv.getItem(i);
                    if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, expected)) {
                        int taken = Math.min(remaining, stack.getCount());
                        stack.shrink(taken);
                        remaining -= taken;
                    }
                }
            }
        };
    }

    @Override
    public ProcedureItemSink inventorySink(Player player) {
        Objects.requireNonNull(player, "player");
        return stack -> {
            ItemStack copy = stack.copy();
            if (!player.getInventory().add(copy) && !copy.isEmpty()) {
                player.drop(copy, false);
            }
        };
    }

    private record Evaluation(
            ValidationResult result,
            Optional<Patient> patient,
            Optional<ProcedureResult> core
    ) {}

    /**
     * A body holder under surgery: a player, or a corpse whose body belongs to the dead player and whose
     * {@code play_time} is frozen (Spec 16.2).
     *
     * @param clock a snapshot
     */
    private record Patient(Entity entity, BodyItems items, BodyClock clock) {
        static Optional<Patient> of(Entity entity) {
            return switch (entity) {
                case ServerPlayer sp -> Optional.of(new Patient(sp, BodyItems.of(sp), RuntimeClocks.of(sp)));
                case CorpseEntity c -> BodyItems.of(c).map(items -> new Patient(c, items, c.bodyClock()));
                default -> Optional.empty();
            };
        }

        Optional<ServerPlayer> player() {
            return entity instanceof ServerPlayer sp ? Optional.of(sp) : Optional.empty();
        }

        BodyState body() {
            return entity.getData(BodyAttachments.BODY);
        }
    }

    private Evaluation evaluate(Procedure procedure, boolean holdsLock) {
        Objects.requireNonNull(procedure, "procedure");
        if (procedure.patient().level().isClientSide()) {
            throw new IllegalStateException("Procedures run on the server only");
        }
        List<ValidationMessage> messages = new ArrayList<>();
        Optional<Patient> resolved = Patient.of(procedure.patient());
        if (resolved.isEmpty()) {
            messages.add(message(ProcedureMessage.Severity.ERROR, NO_BODY, ValidationMessage.BODY_WIDE, List.of()));
            return finish(procedure, messages, Optional.empty(), Optional.empty());
        }
        Patient patient = resolved.get();
        if (patient.entity().isRemoved() || DeathEvents.awaitsRespawn(patient.entity())) {
            messages.add(message(ProcedureMessage.Severity.ERROR, PATIENT_UNAVAILABLE, ValidationMessage.BODY_WIDE,
                    List.of()));
            return finish(procedure, messages, Optional.of(patient), Optional.empty());
        }

        long now = patient.entity().level().getGameTime();
        Map<ItemPayload, ItemStack> customInputs = new LinkedHashMap<>();
        List<io.github.danielosipov.anatomica.core.procedure.ProcedureStep> coreSteps = new ArrayList<>();
        for (int i = 0; i < procedure.steps().size(); i++) {
            ProcedureStep step = procedure.steps().get(i);
            Optional<io.github.danielosipov.anatomica.core.procedure.ProcedureStep> core =
                    ProcedureSteps.toCore(step, patient.items());
            if (core.isEmpty()) {
                ItemStack invalid = ProcedureSteps.inputs(step).stream()
                        .filter(s -> patient.items().toPayload(s).isEmpty()).findFirst().orElseThrow();
                messages.add(message(ProcedureMessage.Severity.ERROR, INVALID_ITEM, i,
                        List.of(invalid.getItem().toString())));
                continue;
            }
            for (ItemStack input : ProcedureSteps.inputs(step)) {
                if (FreshnessApi.isSpoiled(input, now)) {
                    messages.add(message(ProcedureMessage.Severity.ERROR, PART_SPOILED, i,
                            List.of(input.getHoverName().getString())));
                }
                if (!procedure.source().has(input.copyWithCount(requiredUpTo(procedure, i, input)))) {
                    messages.add(message(ProcedureMessage.Severity.ERROR, SOURCE_MISSING_ITEM, i,
                            List.of(input.getHoverName().getString())));
                }
                if (step instanceof ProcedureStep.Custom) {
                    customInputs.putIfAbsent(patient.items().toPayload(input).orElseThrow(), input);
                }
            }
            coreSteps.add(core.get());
        }
        if (coreSteps.size() != procedure.steps().size()) {
            return finish(procedure, messages, Optional.of(patient), Optional.empty());
        }

        boolean locked = !holdsLock && registry.isLocked(patient.entity().getUUID());
        ProcedureResult simulated = new ProcedureEngine(AnatomicaRuntime.body().serverDataPack(),
                ProcedureStepTypeBridge.expanders(customInputs, patient.items())).validate(
                patient.body(), patient.items().owner(), new ProcedurePlan(coreSteps), locked, patient.clock(),
                patient.player().map(ResourceEnvironments::of).orElse(ResourceEnvironment.NONE));
        for (ProcedureMessage m : simulated.messages()) {
            messages.add(message(m.severity(), m.code(), m.stepIndex(), m.args()));
        }
        return finish(procedure, messages, Optional.of(patient), Optional.of(simulated));
    }

    private static Evaluation finish(
            Procedure procedure,
            List<ValidationMessage> messages,
            Optional<Patient> patient,
            Optional<ProcedureResult> core
    ) {
        ProcedureEvent.Validate event = NeoForge.EVENT_BUS.post(new ProcedureEvent.Validate(procedure, messages));
        Optional<TotemInfo> totem = patient.flatMap(Patient::player).map(p -> new TotemInfo(
                p.getMainHandItem().is(Items.TOTEM_OF_UNDYING) || p.getOffhandItem().is(Items.TOTEM_OF_UNDYING),
                totemMode(procedure)));
        return new Evaluation(new ValidationResult(event.messages(), totem), patient, core);
    }

    /** How many items matching {@code target} the inputs of steps {@code 0..index} consume together. */
    private static int requiredUpTo(Procedure procedure, int index, ItemStack target) {
        int count = 0;
        for (int i = 0; i <= index; i++) {
            for (ItemStack input : ProcedureSteps.inputs(procedure.steps().get(i))) {
                if (ItemStack.isSameItemSameComponents(input, target)) {
                    count++;
                }
            }
        }
        return count;
    }

    private static ValidationMessage message(ProcedureMessage.Severity severity, String code, int stepIndex, List<String> args) {
        ValidationMessage.Severity apiSeverity = severity == ProcedureMessage.Severity.ERROR
                ? ValidationMessage.Severity.ERROR
                : ValidationMessage.Severity.WARNING;
        String key = KEY_PREFIX + severity.name().toLowerCase(Locale.ROOT) + "." + code;
        String fallback = args.isEmpty() ? code : code + ":" + " %s".repeat(args.size());
        return new ValidationMessage(apiSeverity, code, stepIndex, args,
                Component.translatableWithFallback(key, fallback, args.toArray()));
    }

    private static boolean sameMessage(ValidationMessage a, ValidationMessage b) {
        return a.severity() == b.severity() && a.code().equals(b.code()) && a.stepIndex() == b.stepIndex()
                && a.args().equals(b.args());
    }

    private final class Instant implements InstantProcedure {
        private final Procedure procedure;
        private final ValidationResult validation;
        private final List<ValidationMessage> acknowledged = new ArrayList<>();

        Instant(Procedure procedure, ValidationResult validation) {
            this.procedure = procedure;
            this.validation = validation;
        }

        @Override
        public Procedure procedure() {
            return procedure;
        }

        @Override
        public ValidationResult validation() {
            return validation;
        }

        @Override
        public InstantProcedure acknowledge(Collection<ValidationMessage> warnings) {
            acknowledged.addAll(warnings);
            return this;
        }

        @Override
        public InstantProcedure acknowledgeAll() {
            return acknowledge(validation.warnings());
        }

        @Override
        public ValidationResult apply() {
            return start(procedure, acknowledged).complete();
        }
    }

    private final class Running implements RunningProcedure {
        private final UUID id;
        private final Procedure procedure;
        private final Patient patient;
        private boolean active = true;
        private boolean sourceLocked;
        /** Set while {@link #lethalComplication()} hurts the patient, so only our damage decides the Totem. */
        private boolean complicating;
        private ComplicationOutcome totemOutcome;

        Running(UUID id, Procedure procedure, Patient patient) {
            this.id = id;
            this.procedure = procedure;
            this.patient = patient;
        }

        @Override
        public Procedure procedure() {
            return procedure;
        }

        @Override
        public UUID id() {
            return id;
        }

        @Override
        public boolean isActive() {
            return active;
        }

        @Override
        public boolean progress(float progress) {
            requireActive();
            if (NeoForge.EVENT_BUS.post(new ProcedureEvent.Progress(procedure, progress)).isCanceled()) {
                abort(ProcedureEvent.Abort.Reason.CANCELLED);
            }
            return active;
        }

        @Override
        public ComplicationOutcome lethalComplication() {
            requireActive();
            if (NeoForge.EVENT_BUS.post(new ProcedureEvent.Risk(procedure)).isCanceled()) {
                return ComplicationOutcome.PREVENTED;
            }
            if (patient.player().isEmpty()) {
                return ComplicationOutcome.SPARED;
            }
            ServerPlayer patient = this.patient.player().get();
            DamageSource source = new DamageSource(patient.level().registryAccess()
                    .registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(SURGICAL_COMPLICATION));
            // Spawn protection would swallow the damage, and the Totem path forbids bypasses_invulnerability (Spike 6).
            patient.spawnInvulnerableTime = 0;
            totemOutcome = null;
            complicating = true;
            try {
                patient.hurt(source, Float.MAX_VALUE);
            } finally {
                complicating = false;
            }
            if (patient.isDeadOrDying()) {
                abort(ProcedureEvent.Abort.Reason.PATIENT_DIED);
                return ComplicationOutcome.DIED;
            }
            if (totemOutcome == null) {
                return ComplicationOutcome.SPARED;
            }
            switch (totemOutcome) {
                case TOTEM_SUCCESS -> {
                    if (active) {
                        complete();
                    }
                }
                case TOTEM_SURVIVED -> abort(ProcedureEvent.Abort.Reason.TOTEM_SURVIVED);
                default -> {
                }
            }
            return totemOutcome;
        }

        @Override
        public ValidationResult complete() {
            return finish(WarningPolicy.ACCEPT_ALL);
        }

        /** Applies the procedure if {@code warnings} accepts the re-validation, or else aborts it. */
        private ValidationResult finish(WarningPolicy warnings) {
            requireActive();
            Evaluation eval;
            try {
                eval = evaluate(procedure, true);
            } catch (RuntimeException ex) {
                // Third-party step types and Validate/Totem listeners run here; they must not leave the body locked.
                end();
                throw ex;
            }
            if (!warnings.accepts(eval.result()) || eval.core().isEmpty()) {
                end();
                NeoForge.EVENT_BUS.post(new ProcedureEvent.Abort(procedure, ProcedureEvent.Abort.Reason.REVALIDATION_FAILED,
                        eval.result()));
                return eval.result();
            }
            List<ItemStack> removed = new ArrayList<>();
            FirstFailure sinkFailures = new FirstFailure();
            BodyState before = patient.body();
            try {
                for (ProcedureStep step : procedure.steps()) {
                    ProcedureSteps.inputs(step).forEach(procedure.source()::take);
                }
                AnatomicaRuntime.body().commitBody(patient.entity(), eval.core().get().state());
                for (ItemPayload payload : eval.core().get().emitted()) {
                    ItemStack stack = patient.items().toStack(payload);
                    removed.add(stack.copy());
                    // The body has already changed: the other items must still come out and Complete must fire.
                    sinkFailures.attempt(() -> procedure.sink().accept(stack));
                }
            } finally {
                // A throwing source, sink, or commit must not leave the patient locked for the rest of the session.
                end();
            }
            NeoForge.EVENT_BUS.post(new ProcedureEvent.Complete(procedure, removed));
            if (patient.entity() instanceof ServerPlayer player) {
                runLifecycleHooks(player, before, eval.core().get().state());
            }
            sinkFailures.rethrow();
            return eval.result();
        }

        @Override
        public ValidationResult revalidate() {
            requireActive();
            return evaluate(procedure, true).result();
        }

        @Override
        public ProcedureOutcome complete(WarningPolicy warnings) {
            Objects.requireNonNull(warnings, "warnings");
            ValidationResult result = finish(warnings);
            return warnings.accepts(result) ? new ProcedureOutcome(Status.APPLIED, result, Optional.empty()) : refused(result);
        }

        @Override
        public void abort() {
            abort(ProcedureEvent.Abort.Reason.REQUESTED);
        }

        void abort(ProcedureEvent.Abort.Reason reason) {
            if (!active) {
                return;
            }
            try {
                end();
            } finally {
                // A throwing source unlock must not hide the abort from listeners.
                NeoForge.EVENT_BUS.post(new ProcedureEvent.Abort(procedure, reason, new ValidationResult(List.of())));
            }
        }

        private void requireActive() {
            if (!active) {
                throw new IllegalStateException("Procedure is no longer active");
            }
        }

        private void end() {
            active = false;
            registry.finish(id);
            if (sourceLocked) {
                sourceLocked = false;
                procedure.source().unlock();
            }
        }
    }

    /** {@code on_remove} of every instance the procedure took out, then {@code on_install} of every new one (8.1). */
    private static void runLifecycleHooks(ServerPlayer player, BodyState before, BodyState after) {
        for (ImplantInstanceRecord gone : before.implants().values()) {
            if (!after.implants().containsKey(gone.instanceId())) {
                EffectHookDispatcher.lifecycle(player, gone, EffectBlock.HookKind.REMOVE, Optional.empty());
            }
        }
        for (ImplantInstanceRecord added : after.implants().values()) {
            if (!before.implants().containsKey(added.instanceId())) {
                EffectHookDispatcher.lifecycle(player, added, EffectBlock.HookKind.INSTALL, Optional.empty());
            }
        }
    }

    /** Reports whether a body is locked (used by commands and tests). */
    public boolean isLocked(UUID holder) {
        return registry.isLocked(holder);
    }
}
