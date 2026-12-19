package io.github.danielosipov.anatomica.api.effect;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * What an effect action runs against.
 *
 * @param holder the body holder
 * @param instanceId the implant instance the action belongs to; empty for resource overflow tier hooks
 * @param implantId the implant definition; empty for resource overflow tier hooks
 * @param trigger what ran the action
 * @param other the attacker for {@link EffectTrigger#DAMAGE_TAKEN} and {@link EffectTrigger#INCOMING_DAMAGE}, the
 *        victim for {@link EffectTrigger#ATTACK}
 * @param amount the damage dealt or taken, for damage triggers
 * @param damageSource the damage source, for damage triggers
 * @param reason the inactive reason, for {@link EffectTrigger#INACTIVE} and {@link EffectTrigger#ACTIVE}
 * @param level the number of active copies of the implant on the body (Spec 8.2 copy-count scaling); 1 for overflow
 *        tiers and deficit rules
 */
public record EffectContext(
        LivingEntity holder,
        Optional<UUID> instanceId,
        Optional<ResourceLocation> implantId,
        EffectTrigger trigger,
        Optional<Entity> other,
        OptionalDouble amount,
        Optional<DamageSource> damageSource,
        Optional<ResourceLocation> reason,
        int level
) {
    /**
     * Validates record invariants.
     */
    public EffectContext {
        Objects.requireNonNull(holder, "holder");
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(implantId, "implantId");
        Objects.requireNonNull(trigger, "trigger");
        Objects.requireNonNull(other, "other");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(damageSource, "damageSource");
        Objects.requireNonNull(reason, "reason");
        if (level < 1) {
            throw new IllegalArgumentException("level must be >= 1");
        }
    }

    /**
     * Creates a context without damage source or reason, at level 1.
     *
     * @param holder the body holder
     * @param instanceId the implant instance
     * @param implantId the implant definition
     * @param trigger what ran the action
     * @param other the other entity of the event
     * @param amount the damage, for damage triggers
     */
    public EffectContext(LivingEntity holder, Optional<UUID> instanceId, Optional<ResourceLocation> implantId,
            EffectTrigger trigger, Optional<Entity> other, OptionalDouble amount) {
        this(holder, instanceId, implantId, trigger, other, amount, Optional.empty(), Optional.empty(), 1);
    }
}
