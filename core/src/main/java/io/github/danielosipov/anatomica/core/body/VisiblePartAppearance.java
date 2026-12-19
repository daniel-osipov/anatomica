package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Objects;
import java.util.Optional;

/**
 * Public appearance snapshot of a single visible limb synced to observing players.
 */
public record VisiblePartAppearance(
        CorePartState state,
        OriginRecord origin,
        Optional<AnatomicaId> replacementId,
        Optional<String> replacementVariant
) {
    /** The holder's own, unmodified part. */
    static final VisiblePartAppearance NATURAL = new VisiblePartAppearance(CorePartState.NATURAL, OriginRecord.SELF,
            Optional.empty(), Optional.empty());

    public VisiblePartAppearance {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(replacementId, "replacementId");
        Objects.requireNonNull(replacementVariant, "replacementVariant");
    }
}
