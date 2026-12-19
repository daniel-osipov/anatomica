package io.github.danielosipov.anatomica.spikes;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/**
 * Spike 6: durational procedures with automatic abort and a lethal complication routed through vanilla's Totem
 * check via a datapack damage type.
 */
public final class Spike6Procedures {
    public static final ResourceKey<DamageType> SURGICAL_COMPLICATION =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID,
                    "surgical_complication"));

    public enum TotemMode { GUARANTEED_SUCCESS, SURVIVE_ONLY, NO_EFFECT, CUSTOM_HANDLING }

    public enum Outcome { SPARED, DIED, TOTEM_SUCCESS, TOTEM_SURVIVED, TOTEM_CUSTOM }

    public enum State { RUNNING, COMPLETED, ABORTED }

    /** A running procedure; the abort reason is recorded so tests can assert "exactly once". */
    public static final class Running {
        public final UUID patient;
        public final Optional<UUID> surgeon;
        public TotemMode totemMode = TotemMode.GUARANTEED_SUCCESS;
        public State state = State.RUNNING;
        public String abortReason;
        public int abortCount;
        public int unlockCount;
        Outcome pendingTotem;

        Running(UUID patient, Optional<UUID> surgeon) {
            this.patient = patient;
            this.surgeon = surgeon;
        }
    }

    private static final Map<UUID, Running> RUNNING = new LinkedHashMap<>();

    private Spike6Procedures() {}

    public static Running start(ServerPlayer patient, Optional<ServerPlayer> surgeon) {
        if (RUNNING.containsKey(patient.getUUID())) {
            throw new IllegalStateException("Body locked");
        }
        Running running = new Running(patient.getUUID(), surgeon.map(ServerPlayer::getUUID));
        RUNNING.put(patient.getUUID(), running);
        return running;
    }

    public static boolean isLocked(UUID patient) {
        return RUNNING.containsKey(patient);
    }

    public static void complete(Running running) {
        if (running.state != State.RUNNING) {
            return;
        }
        running.state = State.COMPLETED;
        end(running);
    }

    public static void abort(Running running, String reason) {
        if (running.state != State.RUNNING) {
            return;
        }
        running.state = State.ABORTED;
        running.abortReason = reason;
        running.abortCount++;
        end(running);
    }

    private static void end(Running running) {
        RUNNING.remove(running.patient);
        running.unlockCount++;
    }

    /**
     * Hurts the patient with the surgical complication damage type and resolves the procedure from what happened.
     */
    public static Outcome lethalComplication(ServerPlayer patient, Running running) {
        DamageSource source = new DamageSource(patient.level().registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(SURGICAL_COMPLICATION));
        running.pendingTotem = null;
        // Spawn protection (60 ticks after join/respawn) would silently swallow the complication; the Totem path
        // forbids bypasses_invulnerability, so clear the timer instead (visibility-only AT).
        patient.spawnInvulnerableTime = 0;
        boolean hurt = patient.hurt(source, Float.MAX_VALUE);
        AnatomicaSpikesMod.LOGGER.info("Spike6 hurt applied={} alive={}", hurt, patient.isAlive());
        if (!hurt && patient.isAlive()) {
            return Outcome.SPARED;
        }
        if (running.pendingTotem == null) {
            return Outcome.DIED;
        }
        Outcome outcome = running.pendingTotem;
        switch (outcome) {
            case TOTEM_SUCCESS -> complete(running);
            case TOTEM_SURVIVED -> abort(running, "totem_survived");
            default -> {
            }
        }
        return outcome;
    }

    public static void onUseTotem(LivingUseTotemEvent event) {
        if (!event.getSource().is(SURGICAL_COMPLICATION)) {
            return;
        }
        Running running = RUNNING.get(event.getEntity().getUUID());
        if (running == null) {
            return;
        }
        switch (running.totemMode) {
            case NO_EFFECT -> event.setCanceled(true);
            case GUARANTEED_SUCCESS -> running.pendingTotem = Outcome.TOTEM_SUCCESS;
            case SURVIVE_ONLY -> running.pendingTotem = Outcome.TOTEM_SURVIVED;
            case CUSTOM_HANDLING -> running.pendingTotem = Outcome.TOTEM_CUSTOM;
        }
    }

    public static void onLivingDeath(LivingDeathEvent event) {
        Running running = RUNNING.get(event.getEntity().getUUID());
        if (running != null) {
            abort(running, "patient_died");
        }
    }

    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        for (Running running : List.copyOf(RUNNING.values())) {
            if (running.patient.equals(id)) {
                abort(running, "patient_logged_out");
            } else if (running.surgeon.filter(id::equals).isPresent()) {
                abort(running, "surgeon_logged_out");
            }
        }
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        abortAll();
    }

    static void abortAll() {
        for (Running running : List.copyOf(RUNNING.values())) {
            abort(running, "server_stopping");
        }
    }
}
