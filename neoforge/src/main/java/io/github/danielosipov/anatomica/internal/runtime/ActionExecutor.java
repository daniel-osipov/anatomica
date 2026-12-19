package io.github.danielosipov.anatomica.internal.runtime;

import io.github.danielosipov.anatomica.api.effect.EffectContext;
import io.github.danielosipov.anatomica.api.effect.EffectTrigger;
import io.github.danielosipov.anatomica.api.effect.EffectType;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.effect.EffectAction;
import io.github.danielosipov.anatomica.core.runtime.InactiveMath;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Runs one-shot effect actions for hooks, overflow tiers and abilities (Spec 8.2). Level-based values resolve at the
 * context's level. A failing action is logged and skipped so one broken mod action never stops the others.
 */
public final class ActionExecutor {
    private static final int MAX_AMPLIFIER = 255;
    private static final int FUNCTION_PERMISSION = 2;

    private ActionExecutor() {}

    public static void run(LivingEntity holder, EffectContext context, Map<String, EffectAction> actions) {
        // on_death runs with the holder already at 0 health; everything else stops when an action kills the holder.
        boolean dead = context.trigger() == EffectTrigger.DEATH;
        for (Map.Entry<String, EffectAction> entry : actions.entrySet()) {
            if (!dead && !holder.isAlive()) {
                return;
            }
            try {
                runOne(holder, context, entry.getValue());
            } catch (RuntimeException ex) {
                AnatomicaMod.LOGGER.error("Effect action '{}' ({}) of {} failed for {}", entry.getKey(),
                        context.trigger(), context.implantId().map(Object::toString).orElse("a tier or deficit"),
                        holder.getScoreboardName(), ex);
            }
        }
    }

    /** A context for {@code instanceId} of {@code holder}'s body (its implant looked up), or a tier when empty. */
    public static Optional<AnatomicaId> implantOf(LivingEntity holder, Optional<UUID> instanceId) {
        return instanceId.map(id -> RuntimeServiceImpl.state(holder).implants().get(id)).map(i -> i.implantId());
    }

    private static void runOne(LivingEntity holder, EffectContext ctx, EffectAction action) {
        int level = ctx.level();
        switch (action) {
            case EffectAction.ApplyMobEffect apply -> living(apply.target(), ctx).ifPresent(target ->
                    BuiltInRegistries.MOB_EFFECT.getHolder(IdConvert.toMc(apply.effect())).ifPresent(effect ->
                            target.addEffect(new MobEffectInstance(effect,
                                    Math.max(1, (int) Math.round(apply.duration().at(level))),
                                    amplifier(apply.amplifier().at(level))), holder)));
            case EffectAction.Damage damage -> ActionTargets.resolve(damage.target(), ctx).ifPresent(target -> {
                ResourceKey<DamageType> type =
                        ResourceKey.create(Registries.DAMAGE_TYPE, IdConvert.toMc(damage.damageType()));
                if (holder.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolder(type).isEmpty()) {
                    throw new IllegalArgumentException("Unknown damage type '" + damage.damageType() + "'");
                }
                float amount = (float) damage.amount().at(level);
                if (amount > 0.0F) {
                    // With PvP or friendly fire off, Vanilla refuses damage by a player, also to themselves.
                    target.hurt(target == holder ? holder.damageSources().source(type)
                            : holder.damageSources().source(type, holder), amount);
                }
            });
            case EffectAction.Heal heal -> living(heal.target(), ctx).ifPresent(target -> {
                float amount = (float) heal.amount().at(level);
                if (amount > 0.0F) {
                    target.heal(amount);
                }
            });
            case EffectAction.RemoveMobEffect remove -> living(remove.target(), ctx).ifPresent(target -> {
                List<Holder<MobEffect>> matching = new ArrayList<>();
                for (MobEffectInstance active : target.getActiveEffects()) {
                    if (IdOrTag.matches(remove.effects(), active.getEffect(), Registries.MOB_EFFECT)) {
                        matching.add(active.getEffect());
                    }
                }
                matching.forEach(target::removeEffect);
            });
            case EffectAction.Air air -> living(air.target(), ctx).ifPresent(target -> {
                int amount = (int) Math.round(air.amount().at(level));
                int next = air.set() ? amount : target.getAirSupply() + amount;
                target.setAirSupply(Mth.clamp(next, 0, target.getMaxAirSupply()));
            });
            case EffectAction.Food food -> ActionTargets.resolve(food.target(), ctx).ifPresent(target -> {
                if (target instanceof Player player) {
                    int hunger = (int) Math.round(food.hunger().at(level));
                    float saturation = (float) food.saturation().at(level);
                    if (hunger != 0 || saturation != 0.0F) {
                        player.getFoodData().eat(hunger, saturation);
                    }
                    float exhaustion = (float) food.exhaustion().at(level);
                    if (exhaustion > 0.0F) {
                        player.causeFoodExhaustion(exhaustion);
                    }
                }
            });
            case EffectAction.Impulse impulse -> ActionTargets.resolve(impulse.target(), ctx).ifPresent(target -> {
                double scale = impulse.scale().at(level);
                Vec3 vec = new Vec3(impulse.x(), impulse.y(), impulse.z()).scale(scale);
                if (impulse.relativeToLook()) {
                    vec = vec.yRot(-target.getYRot() * Mth.DEG_TO_RAD);
                }
                target.push(vec.x, vec.y, vec.z);
                target.hurtMarked = true;
            });
            case EffectAction.Ignite ignite -> ActionTargets.resolve(ignite.target(), ctx).ifPresent(target -> {
                float seconds = (float) ignite.seconds().at(level);
                if (seconds > 0.0F) {
                    target.igniteForSeconds(seconds);
                }
            });
            case EffectAction.Extinguish extinguish -> ActionTargets.resolve(extinguish.target(), ctx)
                    .ifPresent(Entity::clearFire);
            case EffectAction.RunFunction function -> ActionTargets.resolve(function.target(), ctx)
                    .ifPresent(target -> runFunction(holder.getServer(), target, function.function()));
            case EffectAction.Disable disable -> {
                BodyState state = RuntimeServiceImpl.state(holder);
                List<UUID> targets = InactiveMath.targets(RuntimeServiceImpl.pack(),
                        BodyEvaluator.evaluate(state, RuntimeServiceImpl.pack(), holder.getUUID()),
                        state, ctx.instanceId(), disable, bound -> holder.getRandom().nextInt(bound));
                int ticks = (int) Math.min(Integer.MAX_VALUE, disable.durationTicks());
                for (UUID target : targets) {
                    RuntimeServiceImpl.INSTANCE.disable(holder, target, ticks);
                }
            }
            case EffectAction.ResourceChange change -> RuntimeServiceImpl.INSTANCE.addResource(holder,
                    IdConvert.toMc(change.resource()), change.amount().at(level));
            case EffectAction.Procedure procedure -> {
                if (holder instanceof ServerPlayer player) {
                    SurgeryAction.run(player, ctx, procedure);
                } else {
                    AnatomicaMod.LOGGER.debug("Procedure action ({}) refused for {}: living mobs take no procedures",
                            ctx.trigger(), holder.getScoreboardName());
                }
            }
            case EffectAction.Custom custom -> ((EffectType.Action) custom.handle()).run(ctx);
            case EffectAction.Opaque ignored -> { }
        }
    }

    private static Optional<LivingEntity> living(EffectAction.Target target, EffectContext ctx) {
        return ActionTargets.resolve(target, ctx).filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast);
    }

    private static int amplifier(double raw) {
        return (int) Math.max(0, Math.min(MAX_AMPLIFIER, Math.round(raw)));
    }

    /** Like Vanilla's {@code run_function} enchantment effect: as the target, at its position, permission level 2. */
    private static void runFunction(MinecraftServer server, Entity target, AnatomicaId id) {
        var functions = server.getFunctions();
        var function = functions.get(IdConvert.toMc(id));
        if (function.isEmpty()) {
            throw new IllegalArgumentException("Unknown function '" + id + "'");
        }
        CommandSourceStack source = server.createCommandSourceStack()
                .withPermission(FUNCTION_PERMISSION)
                .withSuppressedOutput()
                .withEntity(target)
                .withLevel((ServerLevel) target.level())
                .withPosition(target.position())
                .withRotation(target.getRotationVector());
        functions.execute(function.get(), source);
    }
}
