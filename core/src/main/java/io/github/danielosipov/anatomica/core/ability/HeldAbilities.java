package io.github.danielosipov.anatomica.core.ability;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The abilities one player activated and has not let go of yet (Spec 8.3). Whatever leaves this collection was released,
 * and nothing leaves it twice.
 */
public final class HeldAbilities {
    /**
     * An activated ability whose key is still down.
     *
     * @param byKey whether a mod's key activated it, which names the ability and leaves the instance to the server
     */
    public record Held(UUID instanceId, AnatomicaId abilityId, boolean byKey) {
        public Held {
            Objects.requireNonNull(instanceId, "instanceId");
            Objects.requireNonNull(abilityId, "abilityId");
        }
    }

    private final Set<Held> held = new LinkedHashSet<>();

    public void press(Held pressed) {
        held.add(pressed);
    }

    /**
     * Lets go of an ability.
     *
     * @param instanceId the instance whose hotkey went up; empty for a mod's key
     * @return what this released, which is nothing if it was not held
     */
    public List<Held> release(AnatomicaId abilityId, Optional<UUID> instanceId) {
        return releaseUnless(h -> !h.abilityId().equals(abilityId) || h.byKey() != instanceId.isEmpty()
                || instanceId.isPresent() && !instanceId.get().equals(h.instanceId()));
    }

    /** Lets go of everything that {@code stays} rejects, and returns it in the order it was pressed. */
    public List<Held> releaseUnless(Predicate<Held> stays) {
        List<Held> released = new ArrayList<>(held);
        released.removeIf(stays);
        released.forEach(held::remove);
        return released;
    }
}
