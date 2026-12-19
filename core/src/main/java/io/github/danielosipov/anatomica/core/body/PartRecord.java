package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Persisted Storage Format v1 entry for a single body part.
 */
public record PartRecord(
        CorePartState state,
        OriginRecord origin,
        Optional<UUID> replacementInstanceId,
        Map<AnatomicaId, String> markers
) {
    public static final PartRecord DEFAULT_NATURAL = new PartRecord(
            CorePartState.NATURAL,
            OriginRecord.SELF,
            Optional.empty(),
            Map.of()
    );

    public PartRecord {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(replacementInstanceId, "replacementInstanceId");
        Objects.requireNonNull(markers, "markers");
        markers = Collections.unmodifiableMap(new LinkedHashMap<>(markers));
    }

    public boolean isDefaultNatural() {
        return state == CorePartState.NATURAL
                && origin instanceof OriginRecord.Self
                && replacementInstanceId.isEmpty()
                && markers.isEmpty();
    }
}
