package io.github.danielosipov.anatomica.core.procedure;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Procedures currently running, keyed by procedure ID (Spec 7.3). A patient is locked while one of its procedures
 * runs. Not persisted: callers abort everything on logout, death, and server stop. Server thread only.
 *
 * @param <T> the caller's handle for a running procedure
 */
public final class RunningProcedures<T> {
    /** How a holder takes part in a running procedure. */
    public enum Role { PATIENT, SURGEON }

    /** A running procedure a holder takes part in. */
    public record Involvement<T>(T procedure, Role role) {}

    private record Entry<T>(UUID patient, Optional<UUID> surgeon, T procedure) {}

    private final Map<UUID, Entry<T>> running = new LinkedHashMap<>();

    /** Registers {@code procedure}; returns {@code false} if the patient's body is already locked. */
    public boolean tryStart(UUID procedureId, UUID patient, Optional<UUID> surgeon, T procedure) {
        Objects.requireNonNull(procedureId, "procedureId");
        Objects.requireNonNull(patient, "patient");
        Objects.requireNonNull(surgeon, "surgeon");
        Objects.requireNonNull(procedure, "procedure");
        if (isLocked(patient) || running.containsKey(procedureId)) {
            return false;
        }
        running.put(procedureId, new Entry<>(patient, surgeon, procedure));
        return true;
    }

    /** Removes {@code procedureId}; returns {@code true} only for the call that actually ended it. */
    public boolean finish(UUID procedureId) {
        return running.remove(Objects.requireNonNull(procedureId, "procedureId")) != null;
    }

    public boolean isLocked(UUID patient) {
        Objects.requireNonNull(patient, "patient");
        return running.values().stream().anyMatch(e -> e.patient().equals(patient));
    }

    /** Running procedures {@code holder} takes part in, in start order; a self-surgeon counts as patient. */
    public List<Involvement<T>> involving(UUID holder) {
        Objects.requireNonNull(holder, "holder");
        List<Involvement<T>> out = new ArrayList<>();
        for (Entry<T> e : running.values()) {
            if (e.patient().equals(holder)) {
                out.add(new Involvement<>(e.procedure(), Role.PATIENT));
            } else if (e.surgeon().filter(holder::equals).isPresent()) {
                out.add(new Involvement<>(e.procedure(), Role.SURGEON));
            }
        }
        return out;
    }

    /** Every running procedure, in start order. */
    public List<T> all() {
        return running.values().stream().map(Entry::procedure).toList();
    }
}
