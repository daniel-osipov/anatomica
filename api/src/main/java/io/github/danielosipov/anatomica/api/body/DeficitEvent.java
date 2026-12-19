package io.github.danielosipov.anatomica.api.body;

import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.Event;

/**
 * Fired on the game event bus, server-side, once per committed body change for each deficit rule that becomes active
 * or inactive (Spec 9.1). A rule suppressed by another rule's {@code replaces} counts as inactive.
 */
public abstract class DeficitEvent extends Event {
    private final Entity holder;
    private final ResourceLocation deficitId;

    /**
     * Creates the event.
     *
     * @param holder the body holder
     * @param deficitId the deficit rule
     */
    protected DeficitEvent(Entity holder, ResourceLocation deficitId) {
        this.holder = Objects.requireNonNull(holder, "holder");
        this.deficitId = Objects.requireNonNull(deficitId, "deficitId");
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
     * Returns the deficit rule.
     *
     * @return the rule ID
     */
    public ResourceLocation deficitId() {
        return deficitId;
    }

    /**
     * Fired after a deficit rule became active.
     */
    public static final class Activated extends DeficitEvent {
        /**
         * Creates the event.
         *
         * @param holder the body holder
         * @param deficitId the deficit rule
         */
        public Activated(Entity holder, ResourceLocation deficitId) {
            super(holder, deficitId);
        }
    }

    /**
     * Fired after a deficit rule stopped being active.
     */
    public static final class Deactivated extends DeficitEvent {
        /**
         * Creates the event.
         *
         * @param holder the body holder
         * @param deficitId the deficit rule
         */
        public Deactivated(Entity holder, ResourceLocation deficitId) {
            super(holder, deficitId);
        }
    }
}
