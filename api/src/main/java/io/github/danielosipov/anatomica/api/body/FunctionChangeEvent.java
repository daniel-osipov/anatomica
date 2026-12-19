package io.github.danielosipov.anatomica.api.body;

import java.util.Objects;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.Event;

/**
 * Fired on the game event bus, server-side, once per committed body change that gains or loses functions: after a
 * procedure, a disable starting or ending, or a datapack reload (Spec 17.2).
 */
public final class FunctionChangeEvent extends Event {
    private final Entity holder;
    private final Set<ResourceLocation> gained;
    private final Set<ResourceLocation> lost;

    /**
     * Creates the event.
     *
     * @param holder the body holder
     * @param gained functions present now but not before
     * @param lost functions present before but not now
     */
    public FunctionChangeEvent(Entity holder, Set<ResourceLocation> gained, Set<ResourceLocation> lost) {
        this.holder = Objects.requireNonNull(holder, "holder");
        this.gained = Set.copyOf(gained);
        this.lost = Set.copyOf(lost);
    }

    /**
     * Returns the body holder.
     *
     * @return the holder
     */
    public Entity holder() {
        return holder;
    }

    /**
     * Returns the functions gained.
     *
     * @return an immutable set, possibly empty
     */
    public Set<ResourceLocation> gained() {
        return gained;
    }

    /**
     * Returns the functions lost.
     *
     * @return an immutable set, possibly empty
     */
    public Set<ResourceLocation> lost() {
        return lost;
    }
}
