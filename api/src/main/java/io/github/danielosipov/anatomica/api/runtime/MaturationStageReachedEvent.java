package io.github.danielosipov.anatomica.api.runtime;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;

/**
 * Fired on the game event bus once per maturation stage reached (Spec 6.1), detected lazily while the holder is loaded.
 */
public final class MaturationStageReachedEvent extends Event {
    private final LivingEntity holder;
    private final UUID instanceId;
    private final ResourceLocation implantId;
    private final String counter;
    private final int stage;

    /**
     * Creates the event.
     *
     * @param holder the body holder
     * @param instanceId the instance
     * @param implantId the instance's implant
     * @param counter the counter ID
     * @param stage the stage reached, 1-based
     */
    public MaturationStageReachedEvent(LivingEntity holder, UUID instanceId, ResourceLocation implantId, String counter,
            int stage) {
        this.holder = Objects.requireNonNull(holder, "holder");
        this.instanceId = Objects.requireNonNull(instanceId, "instanceId");
        this.implantId = Objects.requireNonNull(implantId, "implantId");
        this.counter = Objects.requireNonNull(counter, "counter");
        this.stage = stage;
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
     * Returns the counter.
     *
     * @return the counter ID
     */
    public String counter() {
        return counter;
    }

    /**
     * Returns the stage reached.
     *
     * @return the 1-based stage
     */
    public int stage() {
        return stage;
    }
}
