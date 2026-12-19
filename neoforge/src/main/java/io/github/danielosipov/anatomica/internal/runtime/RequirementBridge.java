package io.github.danielosipov.anatomica.internal.runtime;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.condition.ConditionContext;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.Requirements;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSet;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.ConditionReference;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/**
 * The Vanilla predicate bridge for {@code requirements} (Spec 8.2, Spike 14). Predicates parse into
 * {@link LootItemCondition}s: an ID string becomes a {@link ConditionReference}, resolved against the
 * {@code minecraft:predicate} registry when tested, so datapack load order does not matter; an inline object decodes
 * with {@link LootItemCondition#DIRECT_CODEC}. They are tested in a loot context with the holder as
 * {@code this_entity} at its position, plus the damage source and attacker for damage hooks. A predicate that throws
 * counts as failing and is logged once.
 */
public final class RequirementBridge {
    /** {@code this_entity} and {@code origin}; damage parameters only for damage hooks. */
    static final LootContextParamSet PARAMS = LootContextParamSet.builder()
            .required(LootContextParams.THIS_ENTITY)
            .required(LootContextParams.ORIGIN)
            .optional(LootContextParams.DAMAGE_SOURCE)
            .optional(LootContextParams.ATTACKING_ENTITY)
            .optional(LootContextParams.DIRECT_ATTACKING_ENTITY)
            .build();

    private static final Set<Object> REPORTED = Collections.newSetFromMap(new WeakHashMap<>());

    private RequirementBridge() {}

    /** Parses predicates with the registries of the datapack being loaded. */
    public static EffectParser.PredicateFactory factory(HolderLookup.Provider registries) {
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registries);
        return (source, field, json) -> {
            if (json.isJsonPrimitive()) {
                ResourceLocation id = ResourceLocation.tryParse(json.getAsString());
                if (id == null) {
                    throw new DataValidationException(source, field, "Invalid predicate ID '" + json.getAsString() + "'");
                }
                return new ConditionReference(ResourceKey.create(Registries.PREDICATE, id));
            }
            return LootItemCondition.DIRECT_CODEC.parse(ops, json).getOrThrow(
                    message -> new DataValidationException(source, field, "Invalid loot condition: " + message));
        };
    }

    /** The environment for continuous blocks, abilities and non-damage hooks. */
    public static Requirements.Environment env(LivingEntity holder) {
        return env(holder, Optional.empty());
    }

    /** The environment of a damage hook: the loot context also carries the source and its entities. */
    public static Requirements.Environment env(LivingEntity holder, Optional<DamageSource> damage) {
        BodyState state = RuntimeServiceImpl.state(holder);
        ConditionContext.Time time = new ConditionContext.Time(RuntimeClocks.of(holder), state.lastProcedureWorldTime(),
                state.lastProcedurePlayTime());
        LootContext[] context = new LootContext[1];
        return new Requirements.Environment(time, predicate -> {
            if (!(predicate instanceof LootItemCondition condition)) {
                return false;
            }
            if (context[0] == null) {
                context[0] = context(holder, damage);
            }
            try {
                return condition.test(context[0]);
            } catch (RuntimeException ex) {
                synchronized (REPORTED) {
                    if (REPORTED.add(condition)) {
                        AnatomicaMod.LOGGER.warn("Requirement predicate {} failed for {}; treating it as not met",
                                condition, holder.getScoreboardName(), ex);
                    }
                }
                return false;
            }
        }, ResourceEnvironments.of(holder));
    }

    private static LootContext context(LivingEntity holder, Optional<DamageSource> damage) {
        LootParams.Builder params = new LootParams.Builder((ServerLevel) holder.level())
                .withParameter(LootContextParams.THIS_ENTITY, holder)
                .withParameter(LootContextParams.ORIGIN, holder.position());
        damage.ifPresent(source -> {
            Entity attacker = source.getEntity();
            params.withParameter(LootContextParams.DAMAGE_SOURCE, source)
                    .withOptionalParameter(LootContextParams.ATTACKING_ENTITY, attacker)
                    .withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, source.getDirectEntity());
        });
        return new LootContext.Builder(params.create(PARAMS)).create(Optional.empty());
    }
}
