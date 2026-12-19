package io.github.danielosipov.anatomica.core.loadout;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.loadout.MobLoadoutDefinition.Candidate;
import io.github.danielosipov.anatomica.core.loadout.MobLoadoutDefinition.LoadoutSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleSupplier;

/** Rolls loadouts. Every definition rolls on its own and the results add up, so mods do not dilute each other. */
public final class LoadoutRoll {
    private LoadoutRoll() {}

    /**
     * Rolls in ID order: the definition's chance, then one set by weight, then the chance of each of its implants.
     * A chance of 1 takes no roll.
     *
     * @param random rolls in {@code [0, 1)}
     */
    public static Loadout roll(Collection<MobLoadoutDefinition> matching, DoubleSupplier random) {
        Set<AnatomicaId> missing = new LinkedHashSet<>();
        List<ImplantEntry> implants = new ArrayList<>();
        matching.stream().sorted(Comparator.comparing(def -> def.id().toString())).forEach(def -> {
            if (passes(def.chance(), random)) {
                Loadout rolled = rollSet(def, random);
                missing.addAll(rolled.missing());
                implants.addAll(rolled.implants());
            }
        });
        return new Loadout(missing, implants);
    }

    /** Rolls one set of {@code def} and its implants, whatever the definition's own chance. */
    public static Loadout rollSet(MobLoadoutDefinition def, DoubleSupplier random) {
        LoadoutSet set = pick(def.sets(), random);
        List<ImplantEntry> implants = new ArrayList<>();
        for (Candidate candidate : set.implants()) {
            if (passes(candidate.chance(), random)) {
                implants.add(candidate.entry());
            }
        }
        return new Loadout(set.missing(), implants);
    }

    private static boolean passes(double chance, DoubleSupplier random) {
        return chance >= 1.0 || random.getAsDouble() < chance;
    }

    private static LoadoutSet pick(List<LoadoutSet> sets, DoubleSupplier random) {
        long total = sets.stream().mapToLong(LoadoutSet::weight).sum();
        double left = random.getAsDouble() * total;
        for (LoadoutSet set : sets) {
            left -= set.weight();
            if (left < 0.0) {
                return set;
            }
        }
        return sets.getLast();
    }
}
