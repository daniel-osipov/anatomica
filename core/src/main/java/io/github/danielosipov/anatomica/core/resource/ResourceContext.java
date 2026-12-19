package io.github.danielosipov.anatomica.core.resource;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.implant.Upkeep;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.DoubleConsumer;

/**
 * A body, the data pack it is resolved with and which of its instances are attached, for resource math.
 *
 * @param attached instances attached to an existing target or slot (inactive ones included)
 * @param environment the holder's game mode and attributes
 */
public record ResourceContext(AnatomicaDataPack pack, BodyState state, Set<UUID> attached,
        ResourceEnvironment environment) {
    public ResourceContext {
        Objects.requireNonNull(pack, "pack");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(attached, "attached");
        Objects.requireNonNull(environment, "environment");
    }

    public static ResourceContext of(AnatomicaDataPack pack, UUID ownerId, BodyState state,
            ResourceEnvironment environment) {
        return of(pack, state, BodyEvaluator.evaluate(state, pack, ownerId), environment);
    }

    /** With the already evaluated {@code state}. */
    public static ResourceContext of(AnatomicaDataPack pack, BodyState state, EvaluatedBody evaluated,
            ResourceEnvironment environment) {
        return new ResourceContext(pack, state, evaluated.activeInstanceIds(), environment);
    }

    /** The same holder with {@code next}, which must not change what is attached. */
    public ResourceContext withState(BodyState next) {
        return new ResourceContext(pack, next, attached, environment);
    }

    boolean freePower() {
        return environment.freePower();
    }

    /**
     * What {@code def}'s {@code max_attribute} adds to its max. A pool keeps the value stored with its checkpoint until
     * the current one is adopted.
     */
    double attributeMax(ResourceDefinition def) {
        if (def.maxAttribute().isEmpty()) {
            return 0.0;
        }
        PoolResourceRecord stored = def instanceof ResourceDefinition.Pool ? state.resources().get(def.id()) : null;
        return stored != null ? stored.attributeMax() : environment.attribute(def.maxAttribute().get());
    }

    /** The upkeep of {@code inst}, if it is attached. */
    Optional<Upkeep> upkeep(ImplantInstanceRecord inst) {
        return definition(inst).flatMap(ImplantDefinition::upkeep);
    }

    /** What {@code inst} adds to and takes from {@code resource}, if it is attached and uses it. */
    Optional<ImplantResourceUse> use(ImplantInstanceRecord inst, AnatomicaId resource) {
        return definition(inst).map(def -> def.resourceUses().get(resource));
    }

    private Optional<ImplantDefinition> definition(ImplantInstanceRecord inst) {
        return attached.contains(inst.instanceId()) ? pack.implant(inst) : Optional.empty();
    }

    /** Visits the {@code drain_per_tick} of every toggle that is on, on an attached instance without inactive reasons. */
    void forEachToggleDrain(AnatomicaId resource, DoubleConsumer visitor) {
        for (ImplantInstanceRecord inst : state.implants().values()) {
            if (inst.inactive()) {
                continue;
            }
            definition(inst).ifPresent(def -> def.abilities().values().stream()
                    .filter(ability -> Toggles.isOn(inst, ability))
                    .flatMap(ability -> ability.toggle().map(t -> t.drainPerTick().get(resource)).stream())
                    .forEach(visitor::accept));
        }
    }

    /** Visits the upkeep every attached instance without inactive reasons draws from {@code resource}. */
    void forEachUpkeep(AnatomicaId resource, BiConsumer<ImplantInstanceRecord, Upkeep> visitor) {
        for (ImplantInstanceRecord inst : state.implants().values()) {
            if (!inst.inactive()) {
                upkeep(inst).filter(u -> u.resource().equals(resource)).ifPresent(u -> visitor.accept(inst, u));
            }
        }
    }

    /** Visits each attached instance's use of {@code resource}. */
    void forEachUse(AnatomicaId resource, BiConsumer<ImplantInstanceRecord, ImplantResourceUse> visitor) {
        for (ImplantInstanceRecord inst : state.implants().values()) {
            use(inst, resource).ifPresent(use -> visitor.accept(inst, use));
        }
    }
}
