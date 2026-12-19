package io.github.danielosipov.anatomica.api.procedure;

import java.util.Collection;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Validates and runs procedures. Obtain it from {@code AnatomicaApi.procedures()}.
 */
public interface ProcedureService {
    /**
     * Simulates {@code procedure} step by step without changing anything.
     *
     * @param procedure the procedure
     * @return errors and warnings, including ones added by {@link ProcedureEvent.Validate} listeners
     */
    ValidationResult validate(Procedure procedure);

    /**
     * Starts {@code procedure}: validates it, locks the body and the source.
     *
     * @param procedure the procedure
     * @param acknowledgedWarnings warnings the caller confirmed, usually {@code validate(procedure).warnings()}
     * @return the running procedure
     * @throws ProcedureRejectedException if it has errors or unacknowledged warnings, the body is locked, or a
     *         listener cancelled it
     */
    RunningProcedure start(Procedure procedure, Collection<ValidationMessage> acknowledgedWarnings);

    /**
     * Prepares an instant procedure: one that runs without a surgeon, a machine or any elapsed time. It is validated
     * here and changes the body only on {@link InstantProcedure#apply()}. Items for install steps are taken from the
     * steps themselves; remove them from an inventory yourself if they come from one.
     *
     * @param holder the body holder: a player or a corpse
     * @param steps the ordered steps
     * @param sink where removed items go
     * @param cause why it runs
     * @return the validated procedure
     */
    InstantProcedure applyInstant(Entity holder, List<ProcedureStep> steps, ProcedureItemSink sink, ProcedureCause cause);

    /**
     * An item source backed by a player's inventory.
     *
     * @param player the player
     * @return the source
     */
    ProcedureItemSource inventorySource(Player player);

    /**
     * An item sink that adds items to a player's inventory and drops what does not fit.
     *
     * @param player the player
     * @return the sink
     */
    ProcedureItemSink inventorySink(Player player);
}
