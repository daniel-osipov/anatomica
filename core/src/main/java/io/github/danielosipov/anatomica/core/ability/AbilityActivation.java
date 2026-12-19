package io.github.danielosipov.anatomica.core.ability;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.effect.Requirements;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceContext;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceMath;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Server-side validation and commit of active ability activations (Spec 8.3): instance attached and not inactive,
 * cooldown elapsed, pool resources sufficient.
 */
public final class AbilityActivation {
    private AbilityActivation() {}

    public enum Status {
        OK, UNKNOWN_INSTANCE, UNKNOWN_ABILITY, NOT_ATTACHED, INACTIVE, REQUIREMENTS_NOT_MET, ON_COOLDOWN,
        INSUFFICIENT_RESOURCES
    }

    /**
     * @param ability the ability, present unless the status is {@code UNKNOWN_*}
     * @param missingResource the first short resource for {@link Status#INSUFFICIENT_RESOURCES}
     */
    public record Check(Status status, Optional<AbilityDefinition> ability, Optional<AnatomicaId> missingResource) {
        public boolean ok() {
            return status == Status.OK;
        }
    }

    /**
     * A committed activation: resources spent and cooldown started.
     *
     * @param toggledTo for a toggle, its new state
     */
    public record Activation(BodyState state, AbilityDefinition ability, List<AnatomicaId> depleted,
            Optional<Boolean> toggledTo) {}

    /** An effective instance offering an ability. */
    public record Candidate(UUID instanceId, AnatomicaId abilityId) {}

    /** Validates without clocks and with every predicate holding. */
    public static Check validate(AnatomicaDataPack pack, UUID ownerId, BodyState state, UUID instanceId,
            AnatomicaId abilityId, long now) {
        return validate(pack, ownerId, state, instanceId, abilityId, now, Requirements.Environment.NONE);
    }

    /**
     * Checks attachment, inactive reasons (including {@code toggled_off} from a toggle controlling the ability),
     * requirements, cooldown and costs (for a toggle only when it would switch on, and then no drained pool may be left
     * empty and losing). Resources are not checked while power is free (Spec 6.3).
     */
    public static Check validate(AnatomicaDataPack pack, UUID ownerId, BodyState state, UUID instanceId,
            AnatomicaId abilityId, long now, Requirements.Environment env) {
        ImplantInstanceRecord inst = state.implants().get(Objects.requireNonNull(instanceId, "instanceId"));
        if (inst == null) {
            return new Check(Status.UNKNOWN_INSTANCE, Optional.empty(), Optional.empty());
        }
        AbilityDefinition ability = pack.implant(inst)
                .map(def -> def.abilities().get(abilityId))
                .orElse(null);
        if (ability == null) {
            return new Check(Status.UNKNOWN_ABILITY, Optional.empty(), Optional.empty());
        }
        EvaluatedBody evaluated = BodyEvaluator.evaluate(state, pack, ownerId);
        if (!evaluated.activeInstanceIds().contains(instanceId)) {
            return new Check(Status.NOT_ATTACHED, Optional.of(ability), Optional.empty());
        }
        ImplantDefinition def = pack.implant(inst).orElseThrow();
        if (inst.inactive() || Toggles.isOff(def, inst, Toggles.key(abilityId))) {
            return new Check(Status.INACTIVE, Optional.of(ability), Optional.empty());
        }
        if (!def.effectSet().requirements(Toggles.key(abilityId)).test(evaluated, state, pack,
                Optional.of(inst.implantId()), env)) {
            return new Check(Status.REQUIREMENTS_NOT_MET, Optional.of(ability), Optional.empty());
        }
        if (cooldownRemaining(inst, abilityId, now) > 0) {
            return new Check(Status.ON_COOLDOWN, Optional.of(ability), Optional.empty());
        }
        if (env.resources().freePower()) {
            return new Check(Status.OK, Optional.of(ability), Optional.empty());
        }
        ResourceContext ctx = ResourceContext.of(pack, state, evaluated, env.resources());
        for (Map.Entry<AnatomicaId, Double> cost : costsNow(inst, ability).entrySet()) {
            if (!(pack.resources().get(cost.getKey()) instanceof ResourceDefinition.Pool pool)
                    || ResourceMath.pool(pool, ctx, now).current() < cost.getValue()) {
                return new Check(Status.INSUFFICIENT_RESOURCES, Optional.of(ability), Optional.of(cost.getKey()));
            }
        }
        if (ability.isToggle() && !Toggles.isOn(inst, ability)) {
            // Into a drained pool left empty, the toggle would switch off again at once, for nothing.
            ResourceContext on = ctx.withState(Toggles.set(state, instanceId, abilityId, true));
            for (AnatomicaId drained : ability.toggle().orElseThrow().drainPerTick().keySet()) {
                double cost = costsNow(inst, ability).getOrDefault(drained, 0.0);
                if (!(pack.resources().get(drained) instanceof ResourceDefinition.Pool pool)
                        || (ResourceMath.pool(pool, ctx, now).current() - cost <= 0.0
                                && ResourceMath.losing(ResourceMath.netRate(pool, on)))) {
                    return new Check(Status.INSUFFICIENT_RESOURCES, Optional.of(ability), Optional.of(drained));
                }
            }
        }
        return new Check(Status.OK, Optional.of(ability), Optional.empty());
    }

    /** Commits without clocks and with every predicate holding. */
    public static Optional<Activation> commit(AnatomicaDataPack pack, UUID ownerId, BodyState state, UUID instanceId,
            AnatomicaId abilityId, long now) {
        return commit(pack, ownerId, state, instanceId, abilityId, now, Requirements.Environment.NONE);
    }

    /**
     * Validates, then spends costs and starts the cooldown; a toggle switches (costs only when switching on, pools
     * checkpointed first because its drain changes); empty if the activation is not valid.
     */
    public static Optional<Activation> commit(AnatomicaDataPack pack, UUID ownerId, BodyState state, UUID instanceId,
            AnatomicaId abilityId, long now, Requirements.Environment env) {
        Check check = validate(pack, ownerId, state, instanceId, abilityId, now, env);
        if (!check.ok()) {
            return Optional.empty();
        }
        AbilityDefinition ability = check.ability().orElseThrow();
        Optional<ResourceMath.Mutation> spent = ResourceMath.trySpend(
                ResourceContext.of(pack, ownerId, state, env.resources()),
                costsNow(state.implants().get(instanceId), ability), now);
        if (spent.isEmpty()) {
            return Optional.empty();
        }
        BodyState next = spent.get().state();
        Optional<Boolean> toggledTo = Optional.empty();
        if (ability.isToggle()) {
            boolean on = !Toggles.isOn(next.implants().get(instanceId), ability);
            next = Toggles.set(next, instanceId, abilityId, on);
            toggledTo = Optional.of(on);
        }
        if (ability.cooldownTicks() > 0) {
            ImplantInstanceRecord inst = next.implants().get(instanceId);
            Map<AnatomicaId, Long> cooldowns = new LinkedHashMap<>(inst.abilityCooldowns());
            cooldowns.put(abilityId, now + ability.cooldownTicks());
            next = next.withImplant(inst.withAbilityCooldowns(cooldowns));
        }
        return Optional.of(new Activation(next, ability, spent.get().depleted(), toggledTo));
    }

    /** What activating costs now: a toggle that is on switches off for free. */
    private static Map<AnatomicaId, Double> costsNow(ImplantInstanceRecord inst, AbilityDefinition ability) {
        return ability.isToggle() && Toggles.isOn(inst, ability) ? Map.of() : ability.costs();
    }

    /** Ticks until {@code abilityId} on {@code inst} is ready again (0 if ready). */
    public static long cooldownRemaining(ImplantInstanceRecord inst, AnatomicaId abilityId, long now) {
        Long readyAt = inst.abilityCooldowns().get(abilityId);
        return readyAt == null ? 0L : Math.max(0L, readyAt - now);
    }

    /** Abilities triggered by {@code input} on effective (attached, not inactive) instances, in install order. */
    public static List<Candidate> byInput(AnatomicaDataPack pack, UUID ownerId, BodyState state, AbilityInput input) {
        EvaluatedBody evaluated = BodyEvaluator.evaluate(state, pack, ownerId);
        List<Candidate> out = new ArrayList<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            if (!evaluated.isEffective(inst.instanceId())) {
                continue;
            }
            Optional<ImplantDefinition> def = pack.implant(inst);
            if (def.isEmpty()) {
                continue;
            }
            for (AbilityDefinition ability : def.get().abilities().values()) {
                if (ability.input() == input && !Toggles.isOff(def.get(), inst, Toggles.key(ability.id()))) {
                    out.add(new Candidate(inst.instanceId(), ability.id()));
                }
            }
        }
        return out;
    }
}
