package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Functions and deficit rules a holder gained or lost since its previous refresh (Spec 17.2). Deficit sets keep the
 * evaluator's priority order. A {@linkplain #isBaseline() baseline} is the first refresh of a holder: there is
 * nothing to compare against, so it reports no change.
 */
public record BodyChange(
        boolean isBaseline,
        Set<AnatomicaId> gainedFunctions,
        Set<AnatomicaId> lostFunctions,
        Set<AnatomicaId> activatedDeficits,
        Set<AnatomicaId> deactivatedDeficits
) {
    public static final BodyChange BASELINE = new BodyChange(true, Set.of(), Set.of(), Set.of(), Set.of());

    public BodyChange {
        gainedFunctions = ordered(gainedFunctions, "gainedFunctions");
        lostFunctions = ordered(lostFunctions, "lostFunctions");
        activatedDeficits = ordered(activatedDeficits, "activatedDeficits");
        deactivatedDeficits = ordered(deactivatedDeficits, "deactivatedDeficits");
    }

    /** The change from {@code before} to {@code after}. */
    public static BodyChange between(EvaluatedBody before, EvaluatedBody after) {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
        return new BodyChange(false,
                minus(after.functions(), before.functions()),
                minus(before.functions(), after.functions()),
                minus(after.activeDeficits(), before.activeDeficits()),
                minus(before.activeDeficits(), after.activeDeficits()));
    }

    public boolean isEmpty() {
        return gainedFunctions.isEmpty() && lostFunctions.isEmpty()
                && activatedDeficits.isEmpty() && deactivatedDeficits.isEmpty();
    }

    private static Set<AnatomicaId> minus(Set<AnatomicaId> a, Set<AnatomicaId> b) {
        Set<AnatomicaId> out = new LinkedHashSet<>(a);
        out.removeAll(b);
        return out;
    }

    private static Set<AnatomicaId> ordered(Set<AnatomicaId> ids, String name) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(ids, name)));
    }
}
