package io.github.danielosipov.anatomica.core.deficit;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.condition.Condition;
import io.github.danielosipov.anatomica.core.effect.EffectSet;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A loaded deficit rule (Spec 9.1): active while {@code condition} holds, unless a higher active rule
 * {@code replaces} it.
 *
 * @param priority application order; a higher priority wins where two rules set the same value
 * @param replaces rules suppressed while this rule is active
 * @param consequences deficit-only blocks keyed by their JSON key
 * @param effects generic continuous blocks ({@code attribute_modifier}, {@code mob_effect})
 * @param vital whether the rule is life-threatening (Spec 9.1): explicit {@code "vital": true} or any {@code lethal}
 *        block; drives fatal warnings, the {@code permanent} ban and the respawn restore
 * @param rawJson the merged definition, synced to clients and shown by {@code data dump}
 */
public record DeficitDefinition(
        AnatomicaId id,
        Condition condition,
        int priority,
        Set<AnatomicaId> replaces,
        Map<String, DeficitConsequence> consequences,
        EffectSet effects,
        boolean vital,
        JsonObject rawJson
) {
    public DeficitDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(condition, "condition");
        replaces = Set.copyOf(replaces);
        consequences = Collections.unmodifiableMap(new LinkedHashMap<>(consequences));
        Objects.requireNonNull(effects, "effects");
        rawJson = rawJson.deepCopy();
    }
}
