package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Runtime-evaluated snapshot of a single body part after resilient implant resolution.
 */
public record EvaluatedPart(
        AnatomicaId partId,
        CorePartState state,
        Optional<OriginRecord> origin,
        Optional<AnatomicaId> replacementId,
        Optional<UUID> replacementInstanceId,
        Set<AnatomicaId> markers
) {
    public EvaluatedPart {
        Objects.requireNonNull(partId, "partId");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(replacementId, "replacementId");
        Objects.requireNonNull(replacementInstanceId, "replacementInstanceId");
        Objects.requireNonNull(markers, "markers");
        markers = Collections.unmodifiableSet(new LinkedHashSet<>(markers));
    }
}
