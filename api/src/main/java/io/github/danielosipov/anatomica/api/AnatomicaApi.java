package io.github.danielosipov.anatomica.api;

import io.github.danielosipov.anatomica.api.runtime.RuntimeService;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.corpse.CorpseService;
import io.github.danielosipov.anatomica.api.inspection.InspectionService;
import io.github.danielosipov.anatomica.api.item.ItemService;
import io.github.danielosipov.anatomica.api.mob.MobBodyService;
import io.github.danielosipov.anatomica.api.notification.NotificationService;
import io.github.danielosipov.anatomica.api.procedure.ProcedureService;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.ApiStatus;

/**
 * Primary entry point for querying Anatomica body state and invoking library services.
 *
 * {@snippet :
 * boolean seesLeft = AnatomicaApi.body(player)
 *         .map(body -> body.hasFunction(Functions.LEFT_SIGHT))
 *         .orElse(false);
 * ValidationResult check = AnatomicaApi.procedures().validate(procedure);
 * }
 */
public final class AnatomicaApi {
    private static volatile AnatomicaApiProvider provider;

    private AnatomicaApi() {}

    /**
     * Returns whether the Anatomica runtime implementation is loaded and initialized.
     *
     * @return {@code true} if Anatomica is active at runtime
     */
    public static boolean isAvailable() {
        return provider != null;
    }

    /**
     * Queries the immutable anatomical view of a body holder: a player, a corpse, or a mob that was given a
     * body ({@link #mobBodies()}). A client knows only the looks of a mob, so it finds a body there only while
     * the mob looks different from a natural one.
     *
     * @param entity the entity to inspect
     * @return an {@link Optional} containing the read-only {@link BodyView}, or empty if none
     */
    public static Optional<BodyView> body(Entity entity) {
        Objects.requireNonNull(entity, "entity");
        return requireProvider().body(entity);
    }

    /**
     * Returns the procedure service, the only way to change anatomy.
     *
     * @return the procedure service
     */
    public static ProcedureService procedures() {
        return requireProvider().procedures();
    }

    /**
     * Returns the item service for implant, body part, and origin items.
     *
     * @return the item service
     */
    public static ItemService items() {
        return requireProvider().items();
    }

    /**
     * Returns the runtime service for disabling, resources, maturation counters, and active abilities.
     *
     * @return the runtime service
     */
    public static RuntimeService runtime() {
        return requireProvider().runtime();
    }

    /**
     * Returns the inspection service, which streams a full body to another player's client.
     *
     * @return the inspection service
     */
    public static InspectionService inspection() {
        return requireProvider().inspection();
    }

    /**
     * Returns the notification service, which shows messages in players' HUDs.
     *
     * @return the notification service
     */
    public static NotificationService notifications() {
        return requireProvider().notifications();
    }

    /**
     * Returns the corpse service.
     *
     * @return the corpse service
     */
    public static CorpseService corpses() {
        return requireProvider().corpses();
    }

    /**
     * Returns the mob body service.
     *
     * @return the mob body service
     */
    public static MobBodyService mobBodies() {
        return requireProvider().mobBodies();
    }

    /**
     * Internal accessor used by {@link io.github.danielosipov.anatomica.api.decay.FreshnessApi}.
     *
     * @return the freshness service
     */
    @ApiStatus.Internal
    public static io.github.danielosipov.anatomica.api.decay.FreshnessApi.Service freshnessService() {
        return requireProvider().freshness();
    }

    /**
     * Internal bootstrap hook used by the Anatomica runtime module during mod initialization.
     *
     * @param apiProvider the runtime provider implementation
     */
    @ApiStatus.Internal
    public static void setProvider(AnatomicaApiProvider apiProvider) {
        Objects.requireNonNull(apiProvider, "apiProvider");
        if (provider != null) {
            throw new IllegalStateException("AnatomicaApi provider is already registered");
        }
        provider = apiProvider;
    }

    private static AnatomicaApiProvider requireProvider() {
        AnatomicaApiProvider current = provider;
        if (current == null) {
            throw new IllegalStateException("Anatomica runtime is not initialized; check AnatomicaApi.isAvailable()");
        }
        return current;
    }
}
