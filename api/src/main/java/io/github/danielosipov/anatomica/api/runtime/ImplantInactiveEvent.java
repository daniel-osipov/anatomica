package io.github.danielosipov.anatomica.api.runtime;

import java.util.Objects;
import java.util.OptionalInt;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired on the game event bus when an implant instance gains or loses an inactive reason (Spec 8.4). Toggle abilities
 * fire {@link AbilityEvent.Toggled} instead. Reasons cleared by a death fire nothing.
 */
public abstract class ImplantInactiveEvent extends Event {
    private final LivingEntity holder;
    private final UUID instanceId;
    private final ResourceLocation implantId;
    private final ResourceLocation reason;

    /**
     * Creates the event.
     *
     * @param holder the body holder
     * @param instanceId the instance
     * @param implantId the instance's implant
     * @param reason the inactive reason
     */
    protected ImplantInactiveEvent(LivingEntity holder, UUID instanceId, ResourceLocation implantId,
            ResourceLocation reason) {
        this.holder = Objects.requireNonNull(holder, "holder");
        this.instanceId = Objects.requireNonNull(instanceId, "instanceId");
        this.implantId = Objects.requireNonNull(implantId, "implantId");
        this.reason = Objects.requireNonNull(reason, "reason");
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
     * Returns the instance.
     *
     * @return the Instance ID
     */
    public UUID instanceId() {
        return instanceId;
    }

    /**
     * Returns the instance's implant.
     *
     * @return the implant ID
     */
    public ResourceLocation implantId() {
        return implantId;
    }

    /**
     * Returns the inactive reason.
     *
     * @return the reason
     */
    public ResourceLocation reason() {
        return reason;
    }

    /** Why a reason ended. */
    public enum Cause {
        /** Its duration elapsed. */
        EXPIRED,
        /** The runtime service removed it ({@link RuntimeService#removeInactiveReason}, {@link RuntimeService#enable}). */
        REMOVED,
        /** {@code unpowered} ended: the pool reached the restart threshold, or power became free (Spec 6.2, 6.3). */
        POWER_RESTORED
    }

    /**
     * Fired before a reason is added; cancel to prevent it, or change the duration.
     *
     * <p>Exception: for {@link io.github.danielosipov.anatomica.api.body.InactiveReasons#UNPOWERED} it is fired after the
     * pool ran empty and the implant already lost power. Cancelling it or changing the duration has no effect then: no
     * listener can grant power the pool does not have.
     */
    public static final class Start extends ImplantInactiveEvent implements ICancellableEvent {
        private OptionalInt ticks;
        private final boolean wasActive;

        /**
         * Creates the event.
         *
         * @param holder the body holder
         * @param instanceId the instance
         * @param implantId the instance's implant
         * @param reason the reason being added
         * @param ticks the requested duration; empty until removed
         * @param wasActive whether the instance had no inactive reason before
         */
        public Start(LivingEntity holder, UUID instanceId, ResourceLocation implantId, ResourceLocation reason,
                OptionalInt ticks, boolean wasActive) {
            super(holder, instanceId, implantId, reason);
            this.ticks = Objects.requireNonNull(ticks, "ticks");
            this.wasActive = wasActive;
        }

        /**
         * Returns the duration.
         *
         * @return ticks, or empty while the reason lasts until removed
         */
        public OptionalInt ticks() {
            return ticks;
        }

        /**
         * Changes the duration.
         *
         * @param ticks the new duration, each value {@code > 0}; empty to last until removed
         */
        public void setTicks(OptionalInt ticks) {
            Objects.requireNonNull(ticks, "ticks");
            if (ticks.isPresent() && ticks.getAsInt() <= 0) {
                throw new IllegalArgumentException("ticks must be > 0");
            }
            this.ticks = ticks;
        }

        /**
         * Returns whether the instance becomes inactive through this reason (it had none before).
         *
         * @return {@code true} if the instance was active
         */
        public boolean wasActive() {
            return wasActive;
        }
    }

    /**
     * Fired after a reason ended.
     */
    public static final class End extends ImplantInactiveEvent {
        private final Cause cause;
        private final boolean nowActive;

        /**
         * Creates the event.
         *
         * @param holder the body holder
         * @param instanceId the instance
         * @param implantId the instance's implant
         * @param reason the reason that ended
         * @param cause why it ended
         * @param nowActive whether no reason is left
         */
        public End(LivingEntity holder, UUID instanceId, ResourceLocation implantId, ResourceLocation reason, Cause cause,
                boolean nowActive) {
            super(holder, instanceId, implantId, reason);
            this.cause = Objects.requireNonNull(cause, "cause");
            this.nowActive = nowActive;
        }

        /**
         * Returns why the reason ended.
         *
         * @return the cause
         */
        public Cause cause() {
            return cause;
        }

        /**
         * Returns whether the instance has no inactive reason left.
         *
         * @return {@code true} if it is active again (when attached)
         */
        public boolean nowActive() {
            return nowActive;
        }
    }
}
