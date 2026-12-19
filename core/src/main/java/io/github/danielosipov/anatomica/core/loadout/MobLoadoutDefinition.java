package io.github.danielosipov.anatomica.core.loadout;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A {@code mob_loadout} file (Spec 4.1).
 *
 * @param entities entity type IDs and {@code #tags}
 * @param chance how likely a matching mob gets one of the sets
 * @param spawnTypes the spawn types it applies to; empty for all
 */
public record MobLoadoutDefinition(AnatomicaId id, List<String> entities, double chance, Set<String> spawnTypes,
        List<LoadoutSet> sets, JsonObject rawJson) {
    /** One of the alternatives; an empty set gives the mob nothing. */
    public record LoadoutSet(int weight, Set<AnatomicaId> missing, List<Candidate> implants) {
        public LoadoutSet {
            missing = new Loadout(missing, List.of()).missing();
            implants = List.copyOf(implants);
        }
    }

    /** An implant with its own chance. */
    public record Candidate(ImplantEntry entry, double chance) {
        public Candidate {
            Objects.requireNonNull(entry, "entry");
        }
    }

    public MobLoadoutDefinition {
        Objects.requireNonNull(id, "id");
        entities = List.copyOf(entities);
        spawnTypes = Set.copyOf(spawnTypes);
        sets = List.copyOf(sets);
        Objects.requireNonNull(rawJson, "rawJson");
    }

    public boolean allowsSpawn(String spawnType) {
        return spawnTypes.isEmpty() || spawnTypes.contains(spawnType);
    }
}
