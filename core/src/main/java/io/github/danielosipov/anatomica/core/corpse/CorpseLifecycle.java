package io.github.danielosipov.anatomica.core.corpse;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantCarry;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Lazy corpse lifecycle (Spec 16.2): biological contents decay with the corpse's age; a corpse despawns once its
 * lifetime ends or nothing harvestable and unrotted is left.
 */
public final class CorpseLifecycle {
    private CorpseLifecycle() {}

    /**
     * Freshness left for {@code payload} taken from a corpse at {@code now}; empty if it does not decay (mechanical).
     */
    public static OptionalLong remainingFreshness(AnatomicaDataPack pack, ItemPayload payload, CorpseClock clock,
            long now) {
        OptionalLong total = pack.decayTicksFor(payload);
        if (total.isEmpty()) {
            return total;
        }
        return OptionalLong.of(Math.max(0L, total.getAsLong() - clock.ageAt(now)));
    }

    public static boolean shouldDespawn(BodyState body, AnatomicaDataPack pack, CorpseClock clock, long maxLifetime,
            long now) {
        return clock.expired(maxLifetime, now) || !hasHarvestable(body, pack, clock, now);
    }

    /** Whether any natural part or installed implant is still unrotted. */
    public static boolean hasHarvestable(BodyState body, AnatomicaDataPack pack, CorpseClock clock, long now) {
        for (AnatomicaId partId : pack.schema().parts().keySet()) {
            PartRecord part = body.parts().getOrDefault(partId, PartRecord.DEFAULT_NATURAL);
            if (part.state() == CorePartState.NATURAL
                    && fresh(pack, new ItemPayload.NaturalPart(partId, part.origin()), clock, now)) {
                return true;
            }
        }
        for (ImplantInstanceRecord inst : body.implants().values()) {
            if (fresh(pack, new ItemPayload.Implant(inst.implantId(), inst.variant(), inst.origin(),
                    Optional.empty(), ImplantCarry.EMPTY), clock, now)) {
                return true;
            }
        }
        return false;
    }

    private static boolean fresh(AnatomicaDataPack pack, ItemPayload payload, CorpseClock clock, long now) {
        OptionalLong left = remainingFreshness(pack, payload, clock, now);
        return left.isEmpty() || left.getAsLong() > 0L;
    }
}
