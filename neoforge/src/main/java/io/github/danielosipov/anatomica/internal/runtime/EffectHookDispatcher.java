package io.github.danielosipov.anatomica.internal.runtime;

import io.github.danielosipov.anatomica.api.effect.EffectContext;
import io.github.danielosipov.anatomica.api.effect.EffectTrigger;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.data.SkinConfig;
import io.github.danielosipov.anatomica.core.deficit.DeficitConsequence;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.effect.EffectPlan;
import io.github.danielosipov.anatomica.core.effect.EffectSet;
import io.github.danielosipov.anatomica.core.effect.IncomingDamage;
import io.github.danielosipov.anatomica.core.effect.Requirements;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.deficit.DeficitAccess;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Dispatches event hooks (Spec 8.2) of effective implants, active overflow tiers and deficit rules, and the lifecycle
 * hooks of implants. Server only; {@code chance} is rolled with the holder's random source after the
 * {@code damage_types} filter and the {@code requirements} passed.
 *
 * <p>{@code on_incoming_damage} (Spike 15) runs in {@link LivingIncomingDamageEvent}, before shields, invulnerability
 * frames and armor. Its results always apply; its actions and {@code reflect} run only for a hit that will get past
 * the invulnerability frames, so a hit that Vanilla is about to ignore does not trigger them. Reflected damage is
 * thorns damage caused by the holder and never reflects again. Hooks never answer an event that their own actions
 * caused; the results of {@code on_incoming_damage} still apply to it.
 */
public final class EffectHookDispatcher {
    /** Mirrors {@code LivingEntity.hurt}: above this many invulnerability ticks only stronger hits get through. */
    private static final int VANILLA_COOLDOWN_GATE_TICKS = 10;

    private static boolean reflecting;
    /** Holders whose lifecycle hooks are running; also covers hooks those trigger, such as a wound from on_install. */
    private static final Set<UUID> IN_LIFECYCLE = new HashSet<>();
    /** Event hooks whose actions are running. They do not answer what they cause, or two holders could loop forever. */
    private static final Set<RunningHooks> RUNNING = new HashSet<>();

    private EffectHookDispatcher() {}

    public static void onDamagePost(LivingDamageEvent.Post event) {
        Entity attacker = event.getSource().getEntity();
        Optional<DamageSource> source = Optional.of(event.getSource());
        LivingEntity victim = event.getEntity();
        if (BodyHolders.isActive(victim)) {
            fire(victim, EffectBlock.HookKind.DAMAGE_TAKEN, Optional.ofNullable(attacker),
                    OptionalDouble.of(event.getNewDamage()), source);
        }
        if (attacker instanceof LivingEntity holder && BodyHolders.isActive(holder) && attacker != victim) {
            fire(holder, EffectBlock.HookKind.ATTACK, Optional.of(victim),
                    OptionalDouble.of(event.getNewDamage()), source);
        }
    }

    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity holder = event.getEntity();
        if (!BodyHolders.isActive(holder) || !holder.isAlive()) {
            return;
        }
        DamageSource source = event.getSource();
        Optional<Entity> attacker = Optional.ofNullable(source.getEntity());
        List<EffectPlan.HookSource> fired = new ArrayList<>();
        List<IncomingDamage.Contribution> contributions = new ArrayList<>();
        Requirements.Environment env = RequirementBridge.env(holder, Optional.of(source));
        for (EffectPlan.HookSource hook : EffectReconciler.plan(holder).hooks(EffectBlock.HookKind.INCOMING_DAMAGE)) {
            if (passes(holder, hook, Optional.of(source), env)) {
                fired.add(hook);
                hook.hook().result().ifPresent(r -> contributions.add(IncomingDamage.Contribution.of(r, hook.level())));
            }
        }
        addDeficitScales(holder, source, contributions);
        if (fired.isEmpty() && contributions.isEmpty()) {
            return;
        }
        IncomingDamage.Outcome outcome = IncomingDamage.combine(event.getAmount(), contributions);
        if (outcome.cancelled()) {
            event.setCanceled(true);
        } else if (outcome.changed()) {
            event.setAmount((float) outcome.amount());
        }
        if (!landsPastInvulnerability(holder, source, outcome.cancelled() ? outcome.original() : outcome.amount())) {
            return;
        }
        withoutReentry(holder, EffectBlock.HookKind.INCOMING_DAMAGE, () -> {
            for (EffectPlan.HookSource hook : fired) {
                if (gone(holder, hook)) {
                    continue;
                }
                ActionExecutor.run(holder, context(holder, hook, EffectTrigger.INCOMING_DAMAGE, attacker,
                        OptionalDouble.of(event.getAmount()), Optional.of(source), Optional.empty()),
                        hook.hook().actions());
            }
        });
        float reflected = (float) outcome.reflectedDamage();
        if (reflected > 0.0F && !reflecting && attacker.isPresent() && attacker.get() != holder
                && attacker.get().isAlive()) {
            reflecting = true;
            try {
                attacker.get().hurt(holder.damageSources().thorns(holder), reflected);
            } finally {
                reflecting = false;
            }
        }
    }

    /** {@code damage_taken} of active deficits (Spec 9.13). */
    private static void addDeficitScales(LivingEntity holder, DamageSource source,
            List<IncomingDamage.Contribution> out) {
        SkinConfig defaults = RuntimeServiceImpl.pack().model(ModelSections.SKIN);
        for (DeficitConsequence.DamageTaken block : DeficitAccess.enforced(holder).damageTaken()) {
            SkinConfig rule = block.resolve(defaults);
            if (allOrListed(rule.damageTypes(), source)
                    && !IdOrTag.matches(rule.exceptDamageTypes(), source.typeHolder(), Registries.DAMAGE_TYPE)) {
                out.add(IncomingDamage.Contribution.scale(rule.damageScale()));
            }
        }
    }

    /** A {@code damage_types} filter; an empty one matches every source. */
    private static boolean allOrListed(List<String> damageTypes, DamageSource source) {
        return damageTypes.isEmpty() || IdOrTag.matches(damageTypes, source.typeHolder(), Registries.DAMAGE_TYPE);
    }

    public static void onJump(LivingEvent.LivingJumpEvent event) {
        LivingEntity holder = event.getEntity();
        if (BodyHolders.isActive(holder)) {
            fire(holder, EffectBlock.HookKind.JUMP, Optional.empty(), OptionalDouble.empty(), Optional.empty());
        }
    }

    public static void onUseItemFinish(LivingEntityUseItemEvent.Finish event) {
        LivingEntity holder = event.getEntity();
        if (BodyHolders.isActive(holder) && event.getItem().getFoodProperties(holder) != null) {
            fire(holder, EffectBlock.HookKind.EAT, Optional.empty(), OptionalDouble.empty(), Optional.empty());
        }
    }

    /** Runs {@code on_death} hooks of a holder that really dies (its health is already 0). */
    public static void onDeath(LivingEntity holder, Optional<Entity> killer, DamageSource source) {
        Requirements.Environment env = RequirementBridge.env(holder, Optional.of(source));
        for (EffectPlan.HookSource hook : EffectReconciler.plan(holder).hooks(EffectBlock.HookKind.DEATH)) {
            if (passes(holder, hook, Optional.empty(), env)) {
                ActionExecutor.run(holder, context(holder, hook, EffectTrigger.DEATH, killer, OptionalDouble.empty(),
                        Optional.of(source), Optional.empty()), hook.hook().actions());
            }
        }
    }

    static void onTick(LivingEntity holder, long now) {
        List<EffectPlan.HookSource> due = new ArrayList<>();
        for (EffectPlan.HookSource hook : EffectReconciler.plan(holder).hooks(EffectBlock.HookKind.TICK)) {
            if (now % hook.hook().intervalTicks() == 0) {
                due.add(hook);
            }
        }
        if (due.isEmpty()) {
            return;
        }
        Requirements.Environment env = RequirementBridge.env(holder);
        for (EffectPlan.HookSource hook : due) {
            if (passes(holder, hook, Optional.empty(), env)) {
                ActionExecutor.run(holder, context(holder, hook, EffectTrigger.TICK, Optional.empty(),
                        OptionalDouble.empty(), Optional.empty(), Optional.empty()), hook.hook().actions());
            }
        }
    }

    /**
     * Runs the lifecycle hooks of {@code kind} of one instance from its definition, also while the instance is
     * inactive or already removed ({@code on_remove}). Toggles switched off skip the hooks they control.
     *
     * @param inst the instance as it is (or was, for {@code on_remove}) on the body
     * @param reason the inactive reason, for {@code on_inactive} and {@code on_active}
     */
    public static void lifecycle(LivingEntity holder, ImplantInstanceRecord inst, EffectBlock.HookKind kind,
            Optional<AnatomicaId> reason) {
        AnatomicaDataPack pack = RuntimeServiceImpl.pack();
        Optional<ImplantDefinition> def = pack.implant(inst);
        if (def.isEmpty() || !holder.isAlive()) {
            return;
        }
        Map<String, EffectBlock.Hook> hooks = def.get().effectSet().hooks(kind);
        if (hooks.isEmpty()) {
            return;
        }
        BodyState state = RuntimeServiceImpl.state(holder);
        EvaluatedBody evaluated = BodyEvaluator.evaluate(state, pack, holder.getUUID());
        int level = EffectPlan.level(pack, state, evaluated, inst);
        Requirements.Environment env = RequirementBridge.env(holder);
        EffectSet set = def.get().effectSet();
        boolean outermost = IN_LIFECYCLE.add(holder.getUUID());
        try {
            for (Map.Entry<String, EffectBlock.Hook> entry : hooks.entrySet()) {
                if (Toggles.isOff(def.get(), inst, entry.getKey())
                        || !set.requirements(entry.getKey()).test(evaluated, state, pack, Optional.of(inst.implantId()), env)
                        || !roll(holder, entry.getValue().chance())) {
                    continue;
                }
                EffectContext ctx = new EffectContext(holder, Optional.of(inst.instanceId()),
                        Optional.of(IdConvert.toMc(inst.implantId())), trigger(kind), Optional.empty(), OptionalDouble.empty(),
                        Optional.empty(), reason.map(IdConvert::toMc), level);
                ActionExecutor.run(holder, ctx, entry.getValue().actions());
            }
        } finally {
            if (outermost) {
                IN_LIFECYCLE.remove(holder.getUUID());
            }
        }
    }

    /** Whether {@code holder}'s lifecycle hooks are running, so a procedure started now would be nested (Spec 7.7). */
    static boolean inLifecycle(LivingEntity holder) {
        return IN_LIFECYCLE.contains(holder.getUUID());
    }

    /** Whether an earlier action of the same event took the hook's implant out of the body. */
    private static boolean gone(LivingEntity holder, EffectPlan.HookSource hook) {
        return hook.instanceId().isPresent()
                && !RuntimeServiceImpl.state(holder).implants().containsKey(hook.instanceId().get());
    }

    /** The effect level of {@code inst}: its effective copies, at least 1 (Spec 8.1). */
    public static int level(LivingEntity holder, ImplantInstanceRecord inst) {
        AnatomicaDataPack pack = RuntimeServiceImpl.pack();
        BodyState state = RuntimeServiceImpl.state(holder);
        return EffectPlan.level(pack, state, BodyEvaluator.evaluate(state, pack, holder.getUUID()), inst);
    }

    private static void fire(LivingEntity holder, EffectBlock.HookKind kind, Optional<Entity> other,
            OptionalDouble amount, Optional<DamageSource> source) {
        if (!holder.isAlive()) {
            return;
        }
        List<EffectPlan.HookSource> hooks = EffectReconciler.plan(holder).hooks(kind);
        if (hooks.isEmpty()) {
            return;
        }
        withoutReentry(holder, kind, () -> {
            Requirements.Environment env = RequirementBridge.env(holder, source);
            for (EffectPlan.HookSource hook : hooks) {
                if (passes(holder, hook, source, env)) {
                    ActionExecutor.run(holder, context(holder, hook, trigger(kind), other, amount, source,
                            Optional.empty()), hook.hook().actions());
                }
            }
        });
    }

    /** Runs {@code hooks}, unless they were caused by the running hooks of the same kind and holder. */
    private static void withoutReentry(LivingEntity holder, EffectBlock.HookKind kind, Runnable hooks) {
        RunningHooks running = new RunningHooks(holder.getUUID(), kind);
        if (!RUNNING.add(running)) {
            return;
        }
        try {
            hooks.run();
        } finally {
            RUNNING.remove(running);
        }
    }

    private record RunningHooks(UUID holder, EffectBlock.HookKind kind) {}

    /** Damage filter, requirements, then the chance roll. */
    private static boolean passes(LivingEntity holder, EffectPlan.HookSource hook, Optional<DamageSource> source,
            Requirements.Environment env) {
        if (gone(holder, hook)) {
            return false;
        }
        if (source.isPresent() && !allOrListed(hook.hook().damageTypes(), source.get())) {
            return false;
        }
        if (!hook.requirements().isEmpty()) {
            AnatomicaDataPack pack = RuntimeServiceImpl.pack();
            BodyState state = RuntimeServiceImpl.state(holder);
            if (!hook.requirements().test(BodyEvaluator.evaluate(state, pack, holder.getUUID()), state, pack,
                    hook.implantId(), env)) {
                return false;
            }
        }
        return roll(holder, hook.hook().chance());
    }

    private static boolean roll(LivingEntity holder, double chance) {
        return chance >= 1.0 || holder.getRandom().nextDouble() < chance;
    }

    /**
     * Whether a hit of {@code amount} gets past the invulnerability frames ({@code LivingEntity.hurt}): while more than
     * {@value #VANILLA_COOLDOWN_GATE_TICKS} ticks remain, only damage above the last hit gets through, unless the type
     * bypasses the cooldown.
     */
    private static boolean landsPastInvulnerability(LivingEntity holder, DamageSource source, double amount) {
        return holder.invulnerableTime <= VANILLA_COOLDOWN_GATE_TICKS
                || source.is(DamageTypeTags.BYPASSES_COOLDOWN) || amount > holder.lastHurt;
    }

    private static EffectContext context(LivingEntity holder, EffectPlan.HookSource hook, EffectTrigger trigger,
            Optional<Entity> other, OptionalDouble amount, Optional<DamageSource> source,
            Optional<ResourceLocation> reason) {
        return new EffectContext(holder, hook.instanceId(), hook.implantId().map(IdConvert::toMc), trigger, other, amount,
                source, reason, Math.max(1, hook.level()));
    }

    static EffectTrigger trigger(EffectBlock.HookKind kind) {
        return switch (kind) {
            case DAMAGE_TAKEN -> EffectTrigger.DAMAGE_TAKEN;
            case ATTACK -> EffectTrigger.ATTACK;
            case JUMP -> EffectTrigger.JUMP;
            case EAT -> EffectTrigger.EAT;
            case TICK -> EffectTrigger.TICK;
            case DEATH -> EffectTrigger.DEATH;
            case INCOMING_DAMAGE -> EffectTrigger.INCOMING_DAMAGE;
            case INSTALL -> EffectTrigger.INSTALL;
            case REMOVE -> EffectTrigger.REMOVE;
            case INACTIVE -> EffectTrigger.INACTIVE;
            case ACTIVE -> EffectTrigger.ACTIVE;
            case RESPAWN -> EffectTrigger.RESPAWN;
        };
    }
}
