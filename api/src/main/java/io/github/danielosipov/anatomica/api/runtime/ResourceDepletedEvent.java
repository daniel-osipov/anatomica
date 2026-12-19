package io.github.danielosipov.anatomica.api.runtime;

import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;

/**
 * Fired on the game event bus once when a pool resource reaches 0 while its drain exceeds its regeneration (Spec 6).
 * The library takes no further action: listeners may suspend effects or disable implants.
 */
public final class ResourceDepletedEvent extends Event {
    private final LivingEntity holder;
    private final ResourceLocation resource;

    /**
     * Creates the event.
     *
     * @param holder the body holder
     * @param resource the depleted pool resource
     */
    public ResourceDepletedEvent(LivingEntity holder, ResourceLocation resource) {
        this.holder = Objects.requireNonNull(holder, "holder");
        this.resource = Objects.requireNonNull(resource, "resource");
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
     * Returns the depleted resource.
     *
     * @return the resource ID
     */
    public ResourceLocation resource() {
        return resource;
    }
}
