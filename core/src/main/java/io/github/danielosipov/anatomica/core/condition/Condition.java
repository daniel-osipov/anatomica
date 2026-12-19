package io.github.danielosipov.anatomica.core.condition;

import io.github.danielosipov.anatomica.core.AnatomicaId;

/**
 * A parsed, side-effect-free predicate over a body (Spec 5).
 */
public interface Condition {
    /**
     * The registered type ID this condition was parsed from, used in validation messages.
     */
    AnatomicaId typeId();

    boolean test(ConditionContext context);
}
