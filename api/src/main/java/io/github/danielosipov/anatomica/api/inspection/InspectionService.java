package io.github.danielosipov.anatomica.api.inspection;

import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.ApiStatus;

/**
 * Opens inspections. Server-side only.
 *
 * <p>Clients normally receive only their own full body and the public appearance of everyone else. An open inspection
 * streams the target's full body, and every later change, to one viewer, so the viewer's
 * {@link io.github.danielosipov.anatomica.api.AnatomicaApi#body(Entity) AnatomicaApi.body(target)} returns a full view
 * on the client. Deciding who may inspect whom is the calling mod's policy; Anatomica never opens an inspection by itself.
 *
 * <p>An inspection closes when {@link BodyInspection#close()} is called, when the viewer's client releases it (see
 * {@link io.github.danielosipov.anatomica.api.client.BodyWidget#release()}), when the viewer stops tracking the target (distance, dimension change, target removed or
 * logged out), or when the viewer logs out or respawns.
 *
 * {@snippet :
 * // Server side, e.g. when a surgeon uses a scanner on a patient or corpse:
 * BodyInspection inspection = AnatomicaApi.inspection().open(surgeon, patient);
 * inspection.showValidation(AnatomicaApi.procedures().validate(plannedProcedure));
 * }
 */
@ApiStatus.NonExtendable
public interface InspectionService {
    /**
     * Opens an inspection of {@code target} for {@code viewer}, or returns the open one for this pair after resending
     * the full body.
     *
     * @param viewer the player whose client receives the full body
     * @param target a player or corpse that {@code viewer} currently tracks; never {@code viewer} itself
     * @return the open inspection
     * @throws IllegalArgumentException if {@code target} has no body, is {@code viewer}, or is not tracked by
     *         {@code viewer}
     */
    BodyInspection open(ServerPlayer viewer, Entity target);

    /**
     * Returns the open inspection of {@code target} by {@code viewer}, if any.
     *
     * @param viewer the viewing player
     * @param target the inspected entity
     * @return the open inspection, or empty
     */
    Optional<BodyInspection> find(ServerPlayer viewer, Entity target);
}
