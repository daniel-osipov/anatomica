package io.github.danielosipov.anatomica.api.runtime;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired on the game event bus when an implant instance becomes disabled or enabled again (Spec 8.4).
 *
 * @deprecated use {@link ImplantInactiveEvent}, which covers every inactive reason; this event is still fired for
 *     {@link io.github.danielosipov.anatomica.api.body.InactiveReasons#DISABLED} (after the new event, and cancelling
 *     either prevents the disable) and will be removed in 1.0
 */
@Deprecated
public abstract class ImplantDisableEvent extends Event {
    private final LivingEntity holder;
    private final UUID instanceId;
    private final ResourceLocation implantId;

    /**
     * Creates the event.
     *
     * @param holder the body holder
     * @param instanceId the instance
     * @param implantId the instance's implant
     */
    protected ImplantDisableEvent(LivingEntity holder, UUID instanceId, ResourceLocation implantId) {
        this.holder = Objects.requireNonNull(holder, "holder");
        this.instanceId = Objects.requireNonNull(instanceId, "instanceId");
        this.implantId = Objects.requireNonNull(implantId, "implantId");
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

    /** Why a disable ended. */
    public enum Reason {
        /** Its duration elapsed. */
        EXPIRED,
        /** {@link RuntimeService#enable} ended it early. */
        ENABLED
    }

    /**
     * Fired before an instance is disabled; cancel to prevent it, or change the duration.
     */
    public static final class Start extends ImplantDisableEvent implements ICancellableEvent {
        private int ticks;

        /**
         * Creates the event.
         *
         * @param holder the body holder
         * @param instanceId the instance
         * @param implantId the instance's implant
         * @param ticks the requested duration
         */
        public Start(LivingEntity holder, UUID instanceId, ResourceLocation implantId, int ticks) {
            super(holder, instanceId, implantId);
            this.ticks = ticks;
        }

        /**
         * Returns the duration.
         *
         * @return ticks
         */
        public int ticks() {
            return ticks;
        }

        /**
         * Changes the duration.
         *
         * @param ticks the new duration, {@code > 0}
         */
        public void setTicks(int ticks) {
            if (ticks <= 0) {
                throw new IllegalArgumentException("ticks must be > 0");
            }
            this.ticks = ticks;
        }
    }

    /**
     * Fired after a disable ended.
     */
    public static final class End extends ImplantDisableEvent {
        private final Reason reason;

        /**
         * Creates the event.
         *
         * @param holder the body holder
         * @param instanceId the instance
         * @param implantId the instance's implant
         * @param reason why it ended
         */
        public End(LivingEntity holder, UUID instanceId, ResourceLocation implantId, Reason reason) {
            super(holder, instanceId, implantId);
            this.reason = Objects.requireNonNull(reason, "reason");
        }

        /**
         * Returns why the disable ended.
         *
         * @return the reason
         */
        public Reason reason() {
            return reason;
        }
    }
}
