package io.github.danielosipov.anatomica.api.corpse;

import java.util.Optional;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.ApiStatus;

/**
 * Finds and manages corpses (Spec 16.2). Server-side only.
 */
@ApiStatus.NonExtendable
public interface CorpseService {
    /**
     * Returns a view of {@code entity} if it is a corpse.
     *
     * @param entity any entity
     * @return the corpse view, or empty
     */
    Optional<CorpseView> find(Entity entity);

    /**
     * Changes how fast a corpse and its contents age, for example {@code 0.0} while it is cooled. Age already reached
     * is kept.
     *
     * @param corpse the corpse entity
     * @param rate the new rate, finite and {@code >= 0}
     * @throws IllegalArgumentException if {@code corpse} is not a corpse or the rate is invalid
     */
    void setDecayRate(Entity corpse, double rate);

    /**
     * Removes a corpse together with its contents.
     *
     * @param corpse the corpse entity
     * @throws IllegalArgumentException if {@code corpse} is not a corpse
     */
    void discard(Entity corpse);
}
