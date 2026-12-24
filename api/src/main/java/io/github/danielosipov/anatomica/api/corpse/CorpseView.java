package io.github.danielosipov.anatomica.api.corpse;

import java.util.List;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus;

/**
 * A read-only snapshot of a corpse. Its body is available through
 * {@link io.github.danielosipov.anatomica.api.AnatomicaApi#body(Entity)}.
 */
@ApiStatus.NonExtendable
public interface CorpseView {
    /**
     * Returns the corpse entity.
     *
     * @return the entity
     */
    Entity entity();

    /**
     * Returns the UUID of the player who died.
     *
     * @return the owner UUID
     */
    UUID owner();

    /**
     * Returns the name of the player who died.
     *
     * @return the owner name
     */
    String ownerName();

    /**
     * Returns the {@code world_time} at which the corpse appeared.
     *
     * @return the creation world time
     */
    long createdWorldTime();

    /**
     * Returns the rate at which the corpse and its contents age: {@code 1.0} is normal, {@code 0.0} is paused.
     *
     * @return the decay rate
     */
    double decayRate();

    /**
     * Returns the corpse's age in ticks, scaled by its decay rate over time.
     *
     * @return the age
     */
    long ageTicks();

    /**
     * Returns the loose items the corpse holds, such as partial drops.
     *
     * @return copies of the stacks
     */
    List<ItemStack> items();
}
