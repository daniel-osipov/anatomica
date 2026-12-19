package io.github.danielosipov.anatomica.core.loadout;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** What a mob gets, with every chance already rolled. */
public record Loadout(Set<AnatomicaId> missing, List<ImplantEntry> implants) {
    public static final Loadout EMPTY = new Loadout(Set.of(), List.of());

    public Loadout {
        missing = Collections.unmodifiableSet(new LinkedHashSet<>(missing));
        implants = List.copyOf(implants);
    }

    public boolean isEmpty() {
        return missing.isEmpty() && implants.isEmpty();
    }
}
