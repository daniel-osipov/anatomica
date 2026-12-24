package io.github.danielosipov.anatomica.api.inspection;

import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.ApiStatus;

/**
 * One viewer's open inspection of one body (see {@link InspectionService}).
 */
@ApiStatus.NonExtendable
public interface BodyInspection {
    /**
     * Returns the player whose client receives the full body.
     *
     * @return the viewer
     */
    ServerPlayer viewer();

    /**
     * Returns the inspected player or corpse.
     *
     * @return the target
     */
    Entity target();

    /**
     * Returns whether the inspection is still open.
     *
     * @return {@code true} until it is closed, by any means
     */
    boolean isOpen();

    /**
     * Sends a procedure validation result to the viewer. The client shows it next to the inspected body until another
     * result replaces it; an empty result clears it. Ignored once closed.
     *
     * @param result the result of {@link io.github.danielosipov.anatomica.api.procedure.ProcedureService#validate}
     */
    void showValidation(ValidationResult result);

    /**
     * Closes the inspection; the viewer's client falls back to the public appearance. Does nothing if already closed.
     */
    void close();
}
