package io.github.danielosipov.anatomica.internal.runtime;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.data.RuntimeConfig;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.effect.EffectPlan;
import io.github.danielosipov.anatomica.core.effect.Requirements;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.deficit.DeficitAccess;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

/**
 * Applies the continuous part of an {@link EffectPlan} to a server-side holder (Spec 8.2): transient attribute
 * modifiers ({@code anatomica:effect/<instance>/<key>}, {@code anatomica:resource/<ns>/<path>/<tier>/<key>}) and
 * library-owned mob effects with a finite, refreshed duration (Spike 7). Only what differs from the last pass changes.
 */
public final class EffectReconciler {
    private static final String EFFECT_PREFIX = "effect/";
    private static final String RESOURCE_PREFIX = "resource/";

    /** What this library applied to one entity object; a respawned holder is a new entity and starts fresh. */
    private static final class Owned {
        Map<ResourceLocation, Holder<Attribute>> modifiers = new LinkedHashMap<>();
        Map<AnatomicaId, Integer> mobEffects = new LinkedHashMap<>();
    }

    private record CachedPlan(AnatomicaDataPack pack, BodyState state, boolean suspended, long epoch, EffectPlan plan) {}

    private static final Map<LivingEntity, Owned> OWNED = new WeakHashMap<>();
    private static final Map<LivingEntity, CachedPlan> PLANS = new WeakHashMap<>();
    /** Bumped on every runtime poll so the requirements of continuous blocks are re-checked (Spec 8.2). */
    private static final Map<LivingEntity, Long> EPOCHS = new WeakHashMap<>();

    private EffectReconciler() {}

    /**
     * The holder's current plan, recomputed only when the stored body, the datapack, deficit suspension
     * (Creative/Spectator) changed, or a runtime poll re-checks requirements ({@link #recheckRequirements}).
     */
    public static EffectPlan plan(LivingEntity holder) {
        AnatomicaDataPack pack = AnatomicaRuntime.body().serverDataPack();
        BodyState state = BodyHolders.state(holder);
        boolean suspended = DeficitAccess.suspended(holder);
        long epoch = EPOCHS.getOrDefault(holder, 0L);
        CachedPlan cached = PLANS.get(holder);
        if (cached != null && cached.pack() == pack && cached.state() == state && cached.suspended() == suspended
                && cached.epoch() == epoch) {
            return cached.plan();
        }
        Requirements.Environment env = holder.level().isClientSide()
                ? Requirements.Environment.NONE : RequirementBridge.env(holder);
        EffectPlan plan = EffectPlan.of(pack, holder.getUUID(), state, suspended, env);
        PLANS.put(holder, new CachedPlan(pack, state, suspended, epoch, plan));
        return plan;
    }

    /** Makes the next {@link #plan} re-check the requirements of continuous blocks. */
    public static void recheckRequirements(LivingEntity holder) {
        EPOCHS.merge(holder, 1L, Long::sum);
    }

    /** Brings attributes and owned mob effects in line with the plan. Server only; no-op on clients. */
    public static void reconcile(LivingEntity holder) {
        if (holder.level().isClientSide()) {
            return;
        }
        EffectPlan plan = plan(holder);
        Owned owned = OWNED.computeIfAbsent(holder, EffectReconciler::scan);
        reconcileAttributes(holder, plan, owned);
        reconcileMobEffects(holder, plan, owned,
                AnatomicaRuntime.body().serverDataPack().model(ModelSections.RUNTIME));
        removeImmune(holder, plan);
    }

    /** {@code effect_immunity}: blocks matching effects from being applied (Spec 8.2). */
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        LivingEntity holder = event.getEntity();
        if (BodyHolders.isActive(holder)
                && IdOrTag.matches(plan(holder).immunities(), event.getEffectInstance().getEffect(),
                        Registries.MOB_EFFECT)) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    /** Removes effects the holder became immune to. */
    private static void removeImmune(LivingEntity holder, EffectPlan plan) {
        if (plan.immunities().isEmpty()) {
            return;
        }
        List<Holder<MobEffect>> immune = new ArrayList<>();
        for (MobEffectInstance active : holder.getActiveEffects()) {
            if (IdOrTag.matches(plan.immunities(), active.getEffect(), Registries.MOB_EFFECT)) {
                immune.add(active.getEffect());
            }
        }
        immune.forEach(holder::removeEffect);
    }

    /** Forgets cached state of an entity that left the server. */
    public static void forget(LivingEntity holder) {
        OWNED.remove(holder);
        PLANS.remove(holder);
        EPOCHS.remove(holder);
    }

    private static void reconcileAttributes(LivingEntity holder, EffectPlan plan, Owned owned) {
        Map<ResourceLocation, Holder<Attribute>> desired = new LinkedHashMap<>();
        plan.attributeModifiers().forEach((key, block) -> {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, key);
            Optional<Holder.Reference<Attribute>> ref = BuiltInRegistries.ATTRIBUTE.getHolder(IdConvert.toMc(block.attribute()));
            AttributeInstance instance = ref.map(holder::getAttribute).orElse(null);
            if (instance == null) {
                return;
            }
            AttributeModifier.Operation operation = toMc(block.operation());
            AttributeModifier existing = instance.getModifier(id);
            if (existing == null || existing.operation() != operation
                    || Double.compare(existing.amount(), block.amount()) != 0) {
                instance.removeModifier(id);
                instance.addTransientModifier(new AttributeModifier(id, block.amount(), operation));
            }
            desired.put(id, ref.get());
        });
        owned.modifiers.forEach((id, ref) -> {
            if (!ref.equals(desired.get(id))) {
                AttributeInstance instance = holder.getAttribute(ref);
                if (instance != null) {
                    instance.removeModifier(id);
                }
            }
        });
        owned.modifiers = desired;
    }

    private static void reconcileMobEffects(LivingEntity holder, EffectPlan plan, Owned owned, RuntimeConfig config) {
        Map<AnatomicaId, Integer> desired = new LinkedHashMap<>();
        for (Map.Entry<AnatomicaId, EffectPlan.MobEffect> entry : plan.mobEffects().entrySet()) {
            Optional<Holder.Reference<MobEffect>> ref = BuiltInRegistries.MOB_EFFECT.getHolder(IdConvert.toMc(entry.getKey()));
            if (ref.isEmpty()) {
                continue;
            }
            EffectPlan.MobEffect block = entry.getValue();
            refreshOwned(holder, ref.get(), block, config);
            desired.put(entry.getKey(), block.amplifier());
        }
        owned.mobEffects.forEach((effect, amplifier) -> {
            if (!amplifier.equals(desired.get(effect))) {
                BuiltInRegistries.MOB_EFFECT.getHolder(IdConvert.toMc(effect)).ifPresent(ref ->
                        removeOwned(holder, ref, amplifier, config.mobEffectDurationTicks()));
            }
        });
        owned.mobEffects = desired;
    }

    /** Re-applies our effect when missing or running low; never overrides a stronger foreign instance. */
    private static void refreshOwned(LivingEntity holder, Holder<MobEffect> effect, EffectPlan.MobEffect block,
            RuntimeConfig config) {
        MobEffectInstance current = holder.getEffect(effect);
        if (current != null && (current.getAmplifier() > block.amplifier()
                || (current.getAmplifier() == block.amplifier()
                        && (current.isInfiniteDuration() || current.getDuration() >= config.mobEffectRefreshBelowTicks())))) {
            return;
        }
        holder.addEffect(new MobEffectInstance(effect, config.mobEffectDurationTicks(), block.amplifier(),
                block.ambient(), block.showParticles(), true));
    }

    /**
     * Removes the active instance only if it is plausibly ours (our amplifier, finite, within our duration), restoring
     * any weaker instance Vanilla stacked underneath it.
     */
    private static void removeOwned(LivingEntity holder, Holder<MobEffect> effect, int amplifier, int maxDuration) {
        MobEffectInstance current = holder.getEffect(effect);
        if (current == null || current.getAmplifier() != amplifier || current.isInfiniteDuration()
                || current.getDuration() > maxDuration) {
            return;
        }
        MobEffectInstance hidden = hiddenOf(current);
        holder.removeEffect(effect);
        if (hidden != null) {
            holder.addEffect(hidden);
        }
    }

    private static MobEffectInstance hiddenOf(MobEffectInstance instance) {
        // MobEffectInstance.Details is package-private; the public NBT codec exposes the hidden chain (Spike 7).
        if (!(instance.save() instanceof CompoundTag tag) || !tag.contains("hidden_effect", Tag.TAG_COMPOUND)) {
            return null;
        }
        CompoundTag hidden = tag.getCompound("hidden_effect").copy();
        hidden.putString("id", tag.getString("id"));
        return MobEffectInstance.load(hidden);
    }

    /** Adopts library modifiers already on an entity this class has not seen (e.g. copied across a dimension change). */
    private static Owned scan(LivingEntity holder) {
        Owned owned = new Owned();
        BuiltInRegistries.ATTRIBUTE.holders().forEach(ref -> {
            AttributeInstance instance = holder.getAttribute(ref);
            if (instance == null) {
                return;
            }
            for (AttributeModifier modifier : instance.getModifiers()) {
                ResourceLocation id = modifier.id();
                if (id.getNamespace().equals(AnatomicaMod.MOD_ID)
                        && (id.getPath().startsWith(EFFECT_PREFIX) || id.getPath().startsWith(RESOURCE_PREFIX))) {
                    owned.modifiers.put(id, ref);
                }
            }
        });
        return owned;
    }

    private static AttributeModifier.Operation toMc(EffectBlock.Operation operation) {
        return switch (operation) {
            case ADD_VALUE -> AttributeModifier.Operation.ADD_VALUE;
            case ADD_MULTIPLIED_BASE -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
            case ADD_MULTIPLIED_TOTAL -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
        };
    }
}
