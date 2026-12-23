package io.github.danielosipov.anatomica.internal.runtime;

import io.github.danielosipov.anatomica.api.body.InactiveReasons;
import io.github.danielosipov.anatomica.api.effect.EffectContext;
import io.github.danielosipov.anatomica.api.effect.EffectTrigger;
import io.github.danielosipov.anatomica.api.runtime.AbilityEvent;
import io.github.danielosipov.anatomica.api.runtime.ActivationResult;
import io.github.danielosipov.anatomica.api.runtime.BindResult;
import io.github.danielosipov.anatomica.api.runtime.Hotkey;
import io.github.danielosipov.anatomica.api.runtime.ImplantDisableEvent;
import io.github.danielosipov.anatomica.api.runtime.ImplantInactiveEvent;
import io.github.danielosipov.anatomica.api.runtime.ResourceDepletedEvent;
import io.github.danielosipov.anatomica.api.runtime.RuntimeService;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.ability.AbilityDefinition;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import io.github.danielosipov.anatomica.core.ability.AbilityActivation;
import io.github.danielosipov.anatomica.core.ability.Hotkeys;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.MaturationRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.effect.Requirements;
import io.github.danielosipov.anatomica.core.maturation.MaturationDefinition;
import io.github.danielosipov.anatomica.core.maturation.MaturationMath;
import io.github.danielosipov.anatomica.core.resource.PowerMath;
import io.github.danielosipov.anatomica.core.resource.ResourceContext;
import io.github.danielosipov.anatomica.core.resource.ResourceEnvironment;
import io.github.danielosipov.anatomica.core.resource.ResourceMath;
import io.github.danielosipov.anatomica.core.runtime.InactiveMath;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Server implementation of {@link RuntimeService}. Every mutation checkpoints pools at the old rates first, then
 * commits through {@code BodyRuntime.commitRuntime} (owner sync only) and fires its events after the write.
 */
public final class RuntimeServiceImpl implements RuntimeService {
    public static final RuntimeServiceImpl INSTANCE = new RuntimeServiceImpl();

    private RuntimeServiceImpl() {}

    @Override
    public boolean disable(LivingEntity holder, UUID instanceId, int ticks) {
        requireHolder(holder);
        Objects.requireNonNull(instanceId, "instanceId");
        if (ticks <= 0) {
            throw new IllegalArgumentException("Disable duration must be > 0 ticks, was " + ticks);
        }
        requireInstance(holder, instanceId);
        return addReason(holder, instanceId, CoreIds.DISABLED_REASON, OptionalInt.of(ticks));
    }

    @Override
    public boolean enable(LivingEntity holder, UUID instanceId) {
        requireHolder(holder);
        Objects.requireNonNull(instanceId, "instanceId");
        return removeReason(holder, instanceId, CoreIds.DISABLED_REASON);
    }

    @Override
    public boolean addInactiveReason(LivingEntity holder, UUID instanceId, ResourceLocation reason, OptionalInt ticks) {
        requireHolder(holder);
        Objects.requireNonNull(instanceId, "instanceId");
        requireApiReason(reason);
        Objects.requireNonNull(ticks, "ticks");
        if (ticks.isPresent() && ticks.getAsInt() <= 0) {
            throw new IllegalArgumentException("Inactive duration must be > 0 ticks, was " + ticks.getAsInt());
        }
        requireInstance(holder, instanceId);
        return addReason(holder, instanceId, IdConvert.toCore(reason), ticks);
    }

    @Override
    public boolean removeInactiveReason(LivingEntity holder, UUID instanceId, ResourceLocation reason) {
        requireHolder(holder);
        Objects.requireNonNull(instanceId, "instanceId");
        requireApiReason(reason);
        return removeReason(holder, instanceId, IdConvert.toCore(reason));
    }

    @Override
    public Optional<Boolean> toggleState(LivingEntity holder, UUID instanceId, ResourceLocation abilityId) {
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(abilityId, "abilityId");
        if (!BodyHolders.isActive(holder)) {
            requireServer(holder);
            return Optional.empty();
        }
        ImplantInstanceRecord inst = state(holder).implants().get(instanceId);
        if (inst == null) {
            return Optional.empty();
        }
        return pack().implant(inst)
                .map(def -> def.abilities().get(IdConvert.toCore(abilityId)))
                .filter(AbilityDefinition::isToggle)
                .map(ability -> Toggles.isOn(inst, ability));
    }

    @Override
    public boolean setToggle(LivingEntity holder, UUID instanceId, ResourceLocation abilityId, boolean on) {
        requireHolder(holder);
        ImplantInstanceRecord inst = requireInstance(holder, instanceId);
        AnatomicaId ability = IdConvert.toCore(Objects.requireNonNull(abilityId, "abilityId"));
        AbilityDefinition def = pack().implant(inst)
                .map(d -> d.abilities().get(ability))
                .filter(AbilityDefinition::isToggle)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Implant '" + inst.implantId() + "' has no toggle ability '" + abilityId + "'"));
        // On a mob a toggle stays as it is (Spec 8.3).
        if (Toggles.isOn(inst, def) == on || !(holder instanceof ServerPlayer)) {
            return false;
        }
        ResourceMath.Mutation base = checkpoint(holder, RuntimeClocks.of(holder));
        commit(holder, Toggles.set(base.state(), instanceId, ability, on), base.depleted(),
                () -> NeoForge.EVENT_BUS.post(new AbilityEvent.Toggled(holder, instanceId, abilityId, on)));
        return true;
    }

    /**
     * Adds a reason after {@link ImplantInactiveEvent.Start} (and the deprecated {@link ImplantDisableEvent.Start} for
     * {@code disabled}); runs {@code on_inactive} when the instance had no reason before.
     */
    @SuppressWarnings("deprecation")
    boolean addReason(LivingEntity holder, UUID instanceId, AnatomicaId reason, OptionalInt ticks) {
        ImplantInstanceRecord inst = requireInstance(holder, instanceId);
        boolean wasActive = !inst.inactive();
        ResourceLocation implant = IdConvert.toMc(inst.implantId());
        ImplantInactiveEvent.Start event = NeoForge.EVENT_BUS.post(new ImplantInactiveEvent.Start(holder, instanceId,
                implant, IdConvert.toMc(reason), ticks, wasActive));
        if (event.isCanceled()) {
            return false;
        }
        OptionalInt finalTicks = event.ticks();
        if (reason.equals(CoreIds.DISABLED_REASON) && finalTicks.isPresent()) {
            ImplantDisableEvent.Start legacy = NeoForge.EVENT_BUS.post(
                    new ImplantDisableEvent.Start(holder, instanceId, implant, finalTicks.getAsInt()));
            if (legacy.isCanceled()) {
                return false;
            }
            finalTicks = OptionalInt.of(legacy.ticks());
        }
        BodyClock clock = RuntimeClocks.of(holder);
        ResourceMath.Mutation base = checkpoint(holder, clock);
        OptionalLong duration = finalTicks.isPresent() ? OptionalLong.of(finalTicks.getAsInt()) : OptionalLong.empty();
        commit(holder, InactiveMath.addReason(base.state(), instanceId, reason, clock.worldTime(), duration),
                base.depleted(), () -> {
                    ImplantInstanceRecord now = state(holder).implants().get(instanceId);
                    if (wasActive && now != null) {
                        EffectHookDispatcher.lifecycle(holder, now, EffectBlock.HookKind.INACTIVE, Optional.of(reason));
                    }
                });
        return true;
    }

    /** Removes a reason, fires the end events and runs {@code on_active} when no reason is left. */
    boolean removeReason(LivingEntity holder, UUID instanceId, AnatomicaId reason) {
        ImplantInstanceRecord inst = state(holder).implants().get(instanceId);
        if (inst == null || !inst.inactiveReasons().containsKey(reason)) {
            return false;
        }
        ResourceMath.Mutation base = checkpoint(holder, RuntimeClocks.of(holder));
        BodyState before = base.state();
        commit(holder, InactiveMath.removeReason(before, instanceId, reason), base.depleted(),
                () -> reasonsEnded(holder, before, List.of(new InactiveMath.Expiry(instanceId, reason, 0L)),
                        ImplantInactiveEvent.Cause.REMOVED));
        return true;
    }

    /** Fires the end events of reasons that are already cleared from the stored body, then {@code on_active}. */
    @SuppressWarnings("deprecation")
    private static void reasonsEnded(LivingEntity holder, BodyState before, List<InactiveMath.Expiry> ended,
            ImplantInactiveEvent.Cause cause) {
        Set<UUID> reactivated = new HashSet<>();
        for (InactiveMath.Expiry e : ended) {
            ImplantInstanceRecord was = before.implants().get(e.instanceId());
            if (was == null) {
                continue;
            }
            ImplantInstanceRecord now = state(holder).implants().get(e.instanceId());
            boolean nowActive = now != null && !now.inactive();
            ResourceLocation implant = IdConvert.toMc(was.implantId());
            NeoForge.EVENT_BUS.post(new ImplantInactiveEvent.End(holder, e.instanceId(), implant,
                    IdConvert.toMc(e.reason()), cause, nowActive));
            if (e.reason().equals(CoreIds.DISABLED_REASON)) {
                NeoForge.EVENT_BUS.post(new ImplantDisableEvent.End(holder, e.instanceId(), implant,
                        cause == ImplantInactiveEvent.Cause.EXPIRED ? ImplantDisableEvent.Reason.EXPIRED
                                : ImplantDisableEvent.Reason.ENABLED));
            }
            if (nowActive && reactivated.add(e.instanceId())) {
                EffectHookDispatcher.lifecycle(holder, now, EffectBlock.HookKind.ACTIVE, Optional.of(e.reason()));
            }
        }
    }

    private static void requireApiReason(ResourceLocation reason) {
        Objects.requireNonNull(reason, "reason");
        if (InactiveReasons.isLibraryManaged(reason)) {
            throw new IllegalArgumentException("Inactive reason '" + reason + "' is managed by Anatomica");
        }
    }

    @Override
    public double setResource(LivingEntity holder, ResourceLocation resource, double value) {
        requireHolder(holder);
        AnatomicaId id = IdConvert.toCore(Objects.requireNonNull(resource, "resource"));
        long now = RuntimeClocks.of(holder).worldTime();
        ResourceMath.Mutation m = ResourceMath.set(context(holder), id, value, now);
        commit(holder, m.state(), m.depleted());
        return m.state().resources().get(id).current();
    }

    @Override
    public double addResource(LivingEntity holder, ResourceLocation resource, double amount) {
        requireHolder(holder);
        AnatomicaId id = IdConvert.toCore(Objects.requireNonNull(resource, "resource"));
        long now = RuntimeClocks.of(holder).worldTime();
        ResourceContext ctx = context(holder);
        ResourceMath.Mutation base = ResourceMath.checkpoint(ctx, now);
        double before = ResourceMath.pool(ResourceMath.requirePool(pack().resources(), id), ctx.withState(base.state()), now)
                .current();
        ResourceMath.Mutation m = ResourceMath.add(ctx, id, amount, now);
        commit(holder, m.state(), m.depleted());
        return m.state().resources().get(id).current() - before;
    }

    @Override
    public boolean trySpend(LivingEntity holder, Map<ResourceLocation, Double> costs) {
        Objects.requireNonNull(costs, "costs");
        if (!BodyHolders.isActive(holder)) {
            requireServer(holder);
            return false;
        }
        Map<AnatomicaId, Double> core = new LinkedHashMap<>();
        costs.forEach((id, amount) -> core.put(IdConvert.toCore(id), amount));
        Optional<ResourceMath.Mutation> spent = ResourceMath.trySpend(context(holder), core,
                RuntimeClocks.of(holder).worldTime());
        spent.ifPresent(m -> commit(holder, m.state(), m.depleted()));
        return spent.isPresent();
    }

    @Override
    public void setMaturation(LivingEntity holder, UUID instanceId, String counter, long ticks) {
        requireHolder(holder);
        Objects.requireNonNull(counter, "counter");
        ImplantInstanceRecord inst = requireInstance(holder, instanceId);
        MaturationDefinition def = pack().implant(inst)
                .map(d -> d.maturation().get(counter))
                .orElseThrow(() -> new IllegalArgumentException(
                        "Implant '" + inst.implantId() + "' has no maturation counter '" + counter + "'"));
        Map<String, MaturationRecord> records = new LinkedHashMap<>(inst.maturation());
        records.put(counter, MaturationMath.set(def, MaturationMath.recordOf(inst, counter), ticks, RuntimeClocks.of(holder)));
        commit(holder, state(holder).withImplant(inst.withMaturation(records)), List.of());
        RuntimeTicker.poll(holder);
    }

    @Override
    public ActivationResult activateAbility(LivingEntity holder, UUID instanceId, ResourceLocation abilityId) {
        boolean toggle = isToggle(holder, instanceId, abilityId);
        ActivationResult result = activate(holder, instanceId, abilityId);
        if (result == ActivationResult.SUCCESS && !toggle) {
            release(holder, instanceId, abilityId);
        }
        return result;
    }

    /**
     * {@link #activateAbility} for an ability that is held: unless it is a toggle, the caller has to {@link #release} it,
     * once, after a success.
     */
    ActivationResult activate(LivingEntity holder, UUID instanceId, ResourceLocation abilityId) {
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(abilityId, "abilityId");
        if (!(holder instanceof ServerPlayer)) {
            requireServer(holder);
            return ActivationResult.UNKNOWN_INSTANCE;
        }
        AnatomicaDataPack pack = pack();
        AnatomicaId ability = IdConvert.toCore(abilityId);
        long now = RuntimeClocks.of(holder).worldTime();
        Requirements.Environment env = RequirementBridge.env(holder);
        AbilityActivation.Check check = AbilityActivation.validate(pack, holder.getUUID(), state(holder), instanceId,
                ability, now, env);
        if (!check.ok()) {
            return toApi(check.status());
        }
        if (NeoForge.EVENT_BUS.post(new AbilityEvent.Activate(holder, instanceId, abilityId)).isCanceled()) {
            return ActivationResult.CANCELLED;
        }
        Optional<AbilityActivation.Activation> done = AbilityActivation.commit(pack, holder.getUUID(), state(holder),
                instanceId, ability, now, env);
        if (done.isEmpty()) {
            // A Activate listener changed the body; report the fresh reason.
            return toApi(AbilityActivation.validate(pack, holder.getUUID(), state(holder), instanceId, ability, now, env)
                    .status());
        }
        commit(holder, done.get().state(), done.get().depleted(), () -> done.get().toggledTo().ifPresent(on ->
                NeoForge.EVENT_BUS.post(new AbilityEvent.Toggled(holder, instanceId, abilityId, on))));
        NeoForge.EVENT_BUS.post(new AbilityEvent.Activated(holder, instanceId, abilityId));
        ImplantInstanceRecord inst = state(holder).implants().get(instanceId);
        int level = inst == null ? 1 : EffectHookDispatcher.level(holder, inst);
        ActionExecutor.run(holder, new EffectContext(holder, Optional.of(instanceId),
                Optional.ofNullable(inst).map(i -> IdConvert.toMc(i.implantId())), EffectTrigger.ABILITY,
                Optional.empty(), OptionalDouble.empty(), Optional.empty(), Optional.empty(), level),
                done.get().ability().actions());
        return ActivationResult.SUCCESS;
    }

    /**
     * Ends the activation of an ability that is not a toggle (Spec 8.3). The {@code on_release} actions need a living
     * holder and the implant to be installed and working still.
     */
    void release(LivingEntity holder, UUID instanceId, ResourceLocation abilityId) {
        AnatomicaId ability = IdConvert.toCore(abilityId);
        NeoForge.EVENT_BUS.post(new AbilityEvent.Released(holder, instanceId, abilityId));
        Optional<AbilityDefinition> working = definition(holder, instanceId, ability);
        if (working.isEmpty() || !holder.isAlive() || holder.isSpectator()
                || !AnatomicaRuntime.body().evaluate(holder).isEffective(instanceId)) {
            return;
        }
        ImplantInstanceRecord inst = state(holder).implants().get(instanceId);
        ActionExecutor.run(holder, new EffectContext(holder, Optional.of(instanceId),
                Optional.of(IdConvert.toMc(inst.implantId())), EffectTrigger.ABILITY_RELEASE, Optional.empty(),
                OptionalDouble.empty(), Optional.empty(), Optional.empty(), EffectHookDispatcher.level(holder, inst)),
                working.get().releaseActions());
    }

    /** False for an unknown ability; activating it changes nothing either way. */
    static boolean isToggle(LivingEntity holder, UUID instanceId, ResourceLocation abilityId) {
        return holder instanceof ServerPlayer
                && definition(holder, instanceId, IdConvert.toCore(abilityId)).filter(AbilityDefinition::isToggle).isPresent();
    }

    private static Optional<AbilityDefinition> definition(LivingEntity holder, UUID instanceId, AnatomicaId ability) {
        return Optional.ofNullable(state(holder).implants().get(instanceId)).flatMap(pack()::implant)
                .map(def -> def.abilities().get(ability));
    }

    @Override
    public BindResult setHotkey(LivingEntity holder, UUID instanceId, ResourceLocation abilityId,
            Optional<Hotkey> hotkey) {
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(abilityId, "abilityId");
        Objects.requireNonNull(hotkey, "hotkey");
        if (!(holder instanceof ServerPlayer)) {
            requireServer(holder);
            return BindResult.UNKNOWN_INSTANCE;
        }
        BodyState before = state(holder);
        Hotkeys.Outcome outcome = Hotkeys.assign(pack(), before, instanceId, IdConvert.toCore(abilityId),
                hotkey.map(IdConvert::toCore));
        if (outcome.state() != before) {
            commit(holder, outcome.state(), List.of());
        }
        return BindResult.valueOf(outcome.result().name());
    }

    // ---- shared by the ticker, hooks and abilities ----

    private static void commit(LivingEntity holder, BodyState next, List<AnatomicaId> depleted) {
        commit(holder, next, depleted, () -> { });
    }

    /**
     * Writes a runtime-only change that is checkpointed at now, with the power changes it causes at once (an empty pool
     * switches toggles off and sheds upkeep, a full one restarts implants; Spec 6.2).
     *
     * @param announce fires the events of the change itself, after the write and before those of its consequences
     */
    private static void commit(LivingEntity holder, BodyState next, List<AnatomicaId> depleted, Runnable announce) {
        ResourceEnvironment environment = ResourceEnvironments.of(holder);
        PowerMath.Result power = PowerMath.settle(pack(), holder.getUUID(), next, environment,
                RuntimeClocks.of(holder).worldTime());
        BodyState before = state(holder);
        AnatomicaRuntime.body().commitRuntime(holder, power.state());
        PowerWatch.settled(holder, power.state(), pack(), environment, power.nextEvent());
        announce.run();
        announce(holder, before, power, depleted);
    }

    /**
     * Fires what resolving pools, timed reasons and upkeep changed between {@code before} and the stored body.
     *
     * @param depleted pools that ran empty before {@code power} was resolved
     */
    static void announce(LivingEntity holder, BodyState before, PowerMath.Result power, List<AnatomicaId> depleted) {
        Set<AnatomicaId> empty = new LinkedHashSet<>(depleted);
        empty.addAll(power.depleted());
        for (AnatomicaId resource : empty) {
            NeoForge.EVENT_BUS.post(new ResourceDepletedEvent(holder, IdConvert.toMc(resource)));
        }
        for (Toggles.Switched off : power.switchedOff()) {
            NeoForge.EVENT_BUS.post(new AbilityEvent.Toggled(holder, off.instanceId(), IdConvert.toMc(off.abilityId()),
                    false));
        }
        reasonsEnded(holder, before, power.expired(), ImplantInactiveEvent.Cause.EXPIRED);
        List<InactiveMath.Expiry> restored = new ArrayList<>();
        for (PowerMath.Change change : PowerMath.changes(before, power.state())) {
            if (change.powered()) {
                restored.add(new InactiveMath.Expiry(change.instanceId(), CoreIds.UNPOWERED_REASON, 0L));
            } else {
                powerLost(holder, before.implants().get(change.instanceId()));
            }
        }
        reasonsEnded(holder, before, restored, ImplantInactiveEvent.Cause.POWER_RESTORED);
    }

    private static void powerLost(LivingEntity holder, ImplantInstanceRecord before) {
        NeoForge.EVENT_BUS.post(new ImplantInactiveEvent.Start(holder, before.instanceId(),
                IdConvert.toMc(before.implantId()), InactiveReasons.UNPOWERED, OptionalInt.empty(), !before.inactive()));
        ImplantInstanceRecord now = state(holder).implants().get(before.instanceId());
        if (!before.inactive() && now != null) {
            EffectHookDispatcher.lifecycle(holder, now, EffectBlock.HookKind.INACTIVE,
                    Optional.of(CoreIds.UNPOWERED_REASON));
        }
    }

    /** Checkpoints every pool at the current rates, because the game mode is about to change them (Spec 6.3). */
    static void checkpointNow(LivingEntity holder) {
        ResourceMath.Mutation base = checkpoint(holder, RuntimeClocks.of(holder));
        if (base.state() != state(holder)) {
            commit(holder, base.state(), base.depleted());
        }
    }

    /**
     * Stores the pools of a holder who leaves, without sync. If something is due right now it stays for the next login,
     * where its events and hooks can run.
     */
    static void checkpointQuietly(LivingEntity holder) {
        BodyState state = state(holder);
        long now = RuntimeClocks.of(holder).worldTime();
        if (PowerMath.settle(pack(), holder.getUUID(), state, ResourceEnvironments.of(holder), now).state() == state) {
            BodyState next = ResourceMath.checkpoint(context(holder), now).state();
            if (next != state) {
                holder.setData(BodyAttachments.BODY, next);
            }
        }
    }

    static AnatomicaDataPack pack() {
        return AnatomicaRuntime.body().serverDataPack();
    }

    static BodyState state(LivingEntity holder) {
        return BodyHolders.state(holder);
    }

    static ResourceContext context(LivingEntity holder) {
        return ResourceContext.of(pack(), holder.getUUID(), state(holder), ResourceEnvironments.of(holder));
    }

    private static ResourceMath.Mutation checkpoint(LivingEntity holder, BodyClock clock) {
        return ResourceMath.checkpoint(context(holder), clock.worldTime());
    }

    private static ImplantInstanceRecord requireInstance(LivingEntity holder, UUID instanceId) {
        ImplantInstanceRecord inst = state(holder).implants().get(Objects.requireNonNull(instanceId, "instanceId"));
        if (inst == null) {
            throw new IllegalArgumentException("Instance " + instanceId + " is not installed");
        }
        return inst;
    }

    private static void requireHolder(LivingEntity holder) {
        requireServer(holder);
        if (!BodyHolders.isActive(holder)) {
            throw new IllegalArgumentException("Entity " + holder.getUUID() + " has no Anatomica body");
        }
    }

    private static void requireServer(LivingEntity holder) {
        Objects.requireNonNull(holder, "holder");
        if (holder.level().isClientSide()) {
            throw new IllegalStateException("RuntimeService must be called on the logical server");
        }
    }

    private static ActivationResult toApi(AbilityActivation.Status status) {
        return switch (status) {
            case OK -> ActivationResult.SUCCESS;
            case UNKNOWN_INSTANCE -> ActivationResult.UNKNOWN_INSTANCE;
            case UNKNOWN_ABILITY -> ActivationResult.UNKNOWN_ABILITY;
            case NOT_ATTACHED -> ActivationResult.NOT_ATTACHED;
            case INACTIVE -> ActivationResult.INACTIVE;
            case REQUIREMENTS_NOT_MET -> ActivationResult.REQUIREMENTS_NOT_MET;
            case ON_COOLDOWN -> ActivationResult.ON_COOLDOWN;
            case INSUFFICIENT_RESOURCES -> ActivationResult.INSUFFICIENT_RESOURCES;
        };
    }
}
