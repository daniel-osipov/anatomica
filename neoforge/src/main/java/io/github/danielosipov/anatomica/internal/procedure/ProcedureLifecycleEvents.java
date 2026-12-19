package io.github.danielosipov.anatomica.internal.procedure;

import io.github.danielosipov.anatomica.api.procedure.ProcedureEvent.Abort.Reason;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/**
 * Auto-abort (Spec 7.3) and the Totem decision for surgical complications (Spec 7.6, Spike 6).
 */
public final class ProcedureLifecycleEvents {
    private ProcedureLifecycleEvents() {}

    /** Registered at LOWEST without receiving cancelled events, so only deaths that really happen abort. */
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            ProcedureServiceImpl.INSTANCE.abortForPatient(event.getEntity().getUUID(), Reason.PATIENT_DIED);
        }
    }

    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        ProcedureServiceImpl.INSTANCE.abortInvolving(event.getEntity().getUUID(),
                Reason.PATIENT_LOGGED_OUT, Reason.SURGEON_LOGGED_OUT);
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        ProcedureServiceImpl.INSTANCE.abortAll(Reason.SERVER_STOPPING);
    }

    public static void onUseTotem(LivingUseTotemEvent event) {
        if (event.getSource().is(ProcedureServiceImpl.SURGICAL_COMPLICATION)
                && !ProcedureServiceImpl.INSTANCE.onTotem(event.getEntity().getUUID())) {
            event.setCanceled(true);
        }
    }
}
