package io.github.danielosipov.anatomica.core.effect;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.condition.Condition;
import io.github.danielosipov.anatomica.core.condition.ConditionContext;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.resource.ResourceEnvironment;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * When an effect, hook or ability applies (Spec 8.2): a body condition and Vanilla predicates, all of which must hold.
 * Predicates are opaque handles made by the platform ({@link EffectParser.PredicateFactory}); requirements are
 * server-only and never reach a client.
 */
public record Requirements(Optional<Condition> body, List<Object> predicates) {
    public static final Requirements NONE = new Requirements(Optional.empty(), List.of());

    public Requirements {
        Objects.requireNonNull(body, "body");
        predicates = List.copyOf(predicates);
    }

    public boolean isEmpty() {
        return body.isEmpty() && predicates.isEmpty();
    }

    /**
     * What effects, hooks and abilities are checked against besides the body: the clocks for time-based body
     * conditions, a tester for the platform's predicate handles, and the holder's side of resource math.
     */
    public record Environment(ConditionContext.Time time, Predicate<Object> predicates, ResourceEnvironment resources) {
        /** No clocks; every predicate holds. For pure-Java callers that have no world. */
        public static final Environment NONE = new Environment(ConditionContext.Time.ZERO, p -> true);

        public Environment {
            Objects.requireNonNull(time, "time");
            Objects.requireNonNull(predicates, "predicates");
            Objects.requireNonNull(resources, "resources");
        }

        /** With {@link ResourceEnvironment#NONE}. */
        public Environment(ConditionContext.Time time, Predicate<Object> predicates) {
            this(time, predicates, ResourceEnvironment.NONE);
        }
    }

    /**
     * Whether the requirements hold for the holder of {@code evaluated}. {@code "self"} in the body condition resolves
     * to {@code subjectImplant}; unlike install conditions, the body includes the subject.
     */
    public boolean test(EvaluatedBody evaluated, BodyState state, AnatomicaDataPack pack,
            Optional<AnatomicaId> subjectImplant, Environment env) {
        if (isEmpty()) {
            return true;
        }
        if (body.isPresent()) {
            ConditionContext ctx = new ConditionContext(evaluated,
                    state.implants().values().stream().filter(i -> pack.implant(i).isPresent()).toList(),
                    pack::tagsOf, subjectImplant, Optional.empty(), env.time());
            if (!body.get().test(ctx)) {
                return false;
            }
        }
        for (Object predicate : predicates) {
            if (!env.predicates().test(predicate)) {
                return false;
            }
        }
        return true;
    }
}
