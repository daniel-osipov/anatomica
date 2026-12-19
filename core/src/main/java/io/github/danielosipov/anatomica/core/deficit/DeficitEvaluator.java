package io.github.danielosipov.anatomica.core.deficit;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.condition.ConditionContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Selects the active deficit rules of a body (Spec 9.1): every rule whose condition holds, except those named in
 * {@code replaces} of another matching rule, ordered by priority and then ID.
 */
public final class DeficitEvaluator {
    private static final Comparator<DeficitDefinition> ORDER =
            Comparator.comparingInt(DeficitDefinition::priority).thenComparing(d -> d.id().toString());

    private DeficitEvaluator() {}

    /**
     * @param body the evaluated body (its own active deficits are ignored)
     * @param installed the installed implant instances
     * @param tagsOf tag lookup for installed instances, variant included
     */
    public static Set<AnatomicaId> active(Map<AnatomicaId, DeficitDefinition> rules, EvaluatedBody body,
            List<ImplantInstanceRecord> installed, Function<ImplantInstanceRecord, Set<AnatomicaId>> tagsOf) {
        if (rules.isEmpty()) {
            return Set.of();
        }
        ConditionContext ctx = new ConditionContext(body, installed, tagsOf, Optional.empty(), Optional.empty());
        List<DeficitDefinition> matched = new ArrayList<>();
        Set<AnatomicaId> replaced = new HashSet<>();
        for (DeficitDefinition rule : rules.values()) {
            if (rule.condition().test(ctx)) {
                matched.add(rule);
                replaced.addAll(rule.replaces());
            }
        }
        matched.sort(ORDER);
        Set<AnatomicaId> out = new LinkedHashSet<>();
        for (DeficitDefinition rule : matched) {
            if (!replaced.contains(rule.id())) {
                out.add(rule.id());
            }
        }
        return out;
    }
}
