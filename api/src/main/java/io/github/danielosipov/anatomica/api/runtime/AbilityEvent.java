package io.github.danielosipov.anatomica.api.runtime;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired on the game event bus around active ability activations (Spec 8.3).
 */
public abstract class AbilityEvent extends Event {
    private final LivingEntity holder;
    private final UUID instanceId;
    private final ResourceLocation abilityId;

    /**
     * Creates the event.
     *
     * @param holder the body holder
     * @param instanceId the instance offering the ability
     * @param abilityId the ability
     */
    protected AbilityEvent(LivingEntity holder, UUID instanceId, ResourceLocation abilityId) {
        this.holder = Objects.requireNonNull(holder, "holder");
        this.instanceId = Objects.requireNonNull(instanceId, "instanceId");
        this.abilityId = Objects.requireNonNull(abilityId, "abilityId");
    }

    /**
     * Returns the body holder.
     *
     * @return the holder
     */
    public LivingEntity holder() {
        return holder;
    }

    /**
     * Returns the instance offering the ability.
     *
     * @return the Instance ID
     */
    public UUID instanceId() {
        return instanceId;
    }

    /**
     * Returns the ability.
     *
     * @return the ability ID
     */
    public ResourceLocation abilityId() {
        return abilityId;
    }

    /**
     * Fired after the library's checks passed and before costs are spent; cancel to refuse the activation.
     */
    public static final class Activate extends AbilityEvent implements ICancellableEvent {
        /**
         * Creates the event.
         *
         * @param holder the body holder
         * @param instanceId the instance offering the ability
         * @param abilityId the ability
         */
        public Activate(LivingEntity holder, UUID instanceId, ResourceLocation abilityId) {
            super(holder, instanceId, abilityId);
        }
    }

    /**
     * Fired after costs were spent, the cooldown started, and the ability's actions ran.
     */
    public static final class Activated extends AbilityEvent {
        /**
         * Creates the event.
         *
         * @param holder the body holder
         * @param instanceId the instance offering the ability
         * @param abilityId the ability
         */
        public Activated(LivingEntity holder, UUID instanceId, ResourceLocation abilityId) {
            super(holder, instanceId, abilityId);
        }
    }

    /**
     * Fired when the holder lets go of an ability, before its {@code on_release} actions run. Every {@link Activated} of an
     * ability that is not a toggle is followed by exactly one. It comes when the key goes up, or earlier if the holder
     * opens a screen, dies, becomes a spectator or logs out, or if the implant is removed or becomes inactive. Without a
     * key to hold (the radial menu, a Vanilla input, {@link RuntimeService#activateAbility}) it comes right after the
     * ability's actions. The implant may be gone by then.
     */
    public static final class Released extends AbilityEvent {
        /**
         * Creates the event.
         *
         * @param holder the body holder
         * @param instanceId the instance offering the ability
         * @param abilityId the ability
         */
        public Released(LivingEntity holder, UUID instanceId, ResourceLocation abilityId) {
            super(holder, instanceId, abilityId);
        }
    }

    /**
     * Fired after a toggle ability switched (Spec 8.3): by activation, {@link RuntimeService#setToggle}, or a
     * depleted pool switching a draining toggle off. While off, the effects it controls are inactive with reason
     * {@link io.github.danielosipov.anatomica.api.body.InactiveReasons#TOGGLED_OFF}.
     */
    public static final class Toggled extends AbilityEvent {
        private final boolean on;

        /**
         * Creates the event.
         *
         * @param holder the body holder
         * @param instanceId the instance offering the toggle
         * @param abilityId the toggle ability
         * @param on the new state
         */
        public Toggled(LivingEntity holder, UUID instanceId, ResourceLocation abilityId, boolean on) {
            super(holder, instanceId, abilityId);
            this.on = on;
        }

        /**
         * Returns the new state.
         *
         * @return {@code true} if the toggle is now on
         */
        public boolean on() {
            return on;
        }
    }
}
