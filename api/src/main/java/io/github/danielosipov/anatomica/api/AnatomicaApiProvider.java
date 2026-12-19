package io.github.danielosipov.anatomica.api;

import io.github.danielosipov.anatomica.api.runtime.RuntimeService;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.decay.FreshnessApi;
import io.github.danielosipov.anatomica.api.item.ItemService;
import io.github.danielosipov.anatomica.api.mob.MobBodyService;
import io.github.danielosipov.anatomica.api.notification.NotificationService;
import io.github.danielosipov.anatomica.api.procedure.ProcedureService;
import io.github.danielosipov.anatomica.api.corpse.CorpseService;
import io.github.danielosipov.anatomica.api.inspection.InspectionService;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.ApiStatus;

/**
 * Internal service provider interface implemented exclusively by the Anatomica runtime module.
 */
@ApiStatus.Internal
public interface AnatomicaApiProvider {

    /**
     * Resolves a read-only body view for the given body holder.
     *
     * @param entity the target entity
     * @return an {@link Optional} containing the body view, or empty if the entity has no body
     */
    Optional<BodyView> body(Entity entity);

    /**
     * Returns the procedure service.
     *
     * @return the procedure service
     */
    ProcedureService procedures();

    /**
     * Returns the item service.
     *
     * @return the item service
     */
    ItemService items();

    /**
     * Returns the freshness service behind {@link FreshnessApi}.
     *
     * @return the freshness service
     */
    FreshnessApi.Service freshness();

    /**
     * Returns the runtime service.
     *
     * @return the runtime service
     */
    RuntimeService runtime();

    /**
     * Returns the inspection service.
     *
     * @return the inspection service
     */
    InspectionService inspection();

    /**
     * Returns the notification service.
     *
     * @return the notification service
     */
    NotificationService notifications();

    /**
     * Returns the corpse service.
     *
     * @return the corpse service
     */
    CorpseService corpses();

    /**
     * Returns the mob body service.
     *
     * @return the mob body service
     */
    MobBodyService mobBodies();
}
