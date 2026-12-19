package io.github.danielosipov.anatomica.core.deficit;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Parts whose loss is life-threatening (Spec 4.5, 9.1, 16.1): the {@code permanent} ban and the respawn restore both
 * follow the {@code vital} deficit rules, whatever their condition looks like.
 */
public final class VitalParts {
    /** Owner used where no holder exists; vital rules only look at functions, never at origins. */
    private static final UUID NO_OWNER = new UUID(0L, 0L);

    private VitalParts() {}

    /**
     * The removable parts whose absence alone, on an otherwise natural body, activates a vital rule. This is
     * independent of any holder's current state, so {@code permanent} is refused on such a part whether it is
     * natural, missing, or replaced (Spec 4.5).
     */
    public static Set<AnatomicaId> parts(AnatomicaDataPack pack) {
        Set<AnatomicaId> out = new LinkedHashSet<>();
        for (PartDefinition part : pack.schema().parts().values()) {
            if (!part.removable()) {
                continue;
            }
            BodyState single = BodyState.empty().withPartState(pack.schema(), part.id(), CorePartState.MISSING);
            if (!activeVitalRules(single, pack, NO_OWNER).isEmpty()) {
                out.add(part.id());
            }
        }
        return out;
    }

    /**
     * Restores the fewest missing parts so no vital rule is active (Spec 16.1). Every missing part with default
     * functions is first restored to a natural self-origin part (keeping its markers, so a slipped-through
     * {@code permanent} is overridden but stays visible); then, in schema order, each is put back to missing as long
     * as that activates no vital rule the full restore could not already clear.
     *
     * @return {@code state} itself if no vital rule is active
     */
    public static BodyState restore(BodyState state, AnatomicaDataPack pack, UUID ownerId) {
        if (activeVitalRules(state, pack, ownerId).isEmpty()) {
            return state;
        }
        List<AnatomicaId> candidates = new ArrayList<>();
        Map<AnatomicaId, PartRecord> parts = new LinkedHashMap<>(state.parts());
        for (PartDefinition def : pack.schema().parts().values()) {
            PartRecord current = state.parts().get(def.id());
            if (current != null && current.state() == CorePartState.MISSING && !def.defaultFunctions().isEmpty()) {
                candidates.add(def.id());
                put(parts, def.id(), new PartRecord(CorePartState.NATURAL, OriginRecord.SELF, Optional.empty(),
                        current.markers()));
            }
        }
        Set<AnatomicaId> unavoidable = activeVitalRules(state.withParts(parts), pack, ownerId);
        for (AnatomicaId candidate : candidates) {
            Map<AnatomicaId, PartRecord> tentative = new LinkedHashMap<>(parts);
            tentative.put(candidate, state.parts().get(candidate));
            if (unavoidable.containsAll(activeVitalRules(state.withParts(tentative), pack, ownerId))) {
                parts = tentative;
            }
        }
        return state.withParts(parts);
    }

    /** The active rules of {@code state} that are {@code vital}. */
    public static Set<AnatomicaId> activeVitalRules(BodyState state, AnatomicaDataPack pack, UUID ownerId) {
        Set<AnatomicaId> out = new LinkedHashSet<>();
        for (AnatomicaId id : BodyEvaluator.evaluate(state, pack, ownerId).activeDeficits()) {
            DeficitDefinition rule = pack.deficits().get(id);
            if (rule != null && rule.vital()) {
                out.add(id);
            }
        }
        return out;
    }

    private static void put(Map<AnatomicaId, PartRecord> parts, AnatomicaId id, PartRecord record) {
        if (record.isDefaultNatural()) {
            parts.remove(id);
        } else {
            parts.put(id, record);
        }
    }
}
