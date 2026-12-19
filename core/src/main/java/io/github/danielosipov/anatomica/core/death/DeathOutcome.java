package io.github.danielosipov.anatomica.core.death;

import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The result of routing a body on death (Spec 16.1).
 *
 * @param respawnBody the body the respawned holder gets
 * @param corpseBody the harvestable corpse body; present only when corpses are enabled and the death was not in the
 *        Void
 * @param drops items to drop at the death position
 * @param effectiveRouting the routing each known implant actually took (after cascades, corpse fallback and Void)
 * @param corpseHasContents whether the corpse body holds anything harvestable
 */
public record DeathOutcome(
        BodyState respawnBody,
        Optional<BodyState> corpseBody,
        List<ItemPayload> drops,
        Map<UUID, DeathRouting> effectiveRouting,
        boolean corpseHasContents
) {
    public DeathOutcome {
        Objects.requireNonNull(respawnBody, "respawnBody");
        Objects.requireNonNull(corpseBody, "corpseBody");
        drops = List.copyOf(drops);
        effectiveRouting = Collections.unmodifiableMap(new LinkedHashMap<>(effectiveRouting));
    }
}
