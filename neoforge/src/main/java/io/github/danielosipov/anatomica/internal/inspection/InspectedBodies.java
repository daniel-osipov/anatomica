package io.github.danielosipov.anatomica.internal.inspection;

import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import io.github.danielosipov.anatomica.core.body.BodyState;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Client-side copies of bodies the server streams to this viewer, keyed by entity ID. Written only on the client
 * thread; contains no client-only types so the common body port can read it.
 */
public final class InspectedBodies {
    /** A streamed body and the latest validation messages for it. */
    public record Inspected(BodyState state, List<ValidationMessage> messages) {
        public Inspected {
            messages = List.copyOf(messages);
        }
    }

    private static final Map<Integer, Inspected> BY_ENTITY_ID = new HashMap<>();

    private InspectedBodies() {}

    public static Optional<Inspected> get(int entityId) {
        return Optional.ofNullable(BY_ENTITY_ID.get(entityId));
    }

    public static void put(int entityId, Inspected inspected) {
        BY_ENTITY_ID.put(entityId, inspected);
    }

    public static void remove(int entityId) {
        BY_ENTITY_ID.remove(entityId);
    }

    public static void clear() {
        BY_ENTITY_ID.clear();
    }
}
