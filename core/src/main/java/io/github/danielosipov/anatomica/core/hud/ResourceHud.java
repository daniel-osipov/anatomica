package io.github.danielosipov.anatomica.core.hud;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.AbilityDefinition;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** The {@code hud} setting of a resource, by its JSON name (Spec 6, 13). */
public enum ResourceHud {
    /** A pool while an installed implant uses it or while it is not full; an allocation never. */
    AUTO("auto"),
    ALWAYS("always"),
    /** Only where an implant's {@code hud} block asks for it. */
    NEVER("never");

    private final String wireName;

    ResourceHud(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    /** When a client shows one resource of its own player; the client knows the values but not the definitions. */
    public enum Rule {
        NEVER, WHEN_NOT_FULL, ALWAYS;

        /** Whether to show {@code current} of {@code max}; a resource without capacity is never shown. */
        public boolean shows(double current, double max) {
            return max > 0.0 && (this == ALWAYS || this == WHEN_NOT_FULL && current < max);
        }
    }

    /** The rule of every defined resource for this body. */
    public static Map<AnatomicaId, Rule> rules(AnatomicaDataPack pack, BodyState state, EvaluatedBody evaluated) {
        Set<AnatomicaId> used = used(pack, state, evaluated);
        Map<AnatomicaId, Rule> out = new LinkedHashMap<>();
        pack.resources().forEach((id, def) -> out.put(id, switch (def.hud()) {
            case ALWAYS -> Rule.ALWAYS;
            case NEVER -> Rule.NEVER;
            case AUTO -> {
                if (def instanceof ResourceDefinition.Allocation) {
                    yield Rule.NEVER;
                }
                yield used.contains(id) ? Rule.ALWAYS : Rule.WHEN_NOT_FULL;
            }
        }));
        return out;
    }

    /** Resources an attached implant supplies, consumes, spends on an ability or drains with a toggle. */
    private static Set<AnatomicaId> used(AnatomicaDataPack pack, BodyState state, EvaluatedBody evaluated) {
        Set<AnatomicaId> out = new HashSet<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            ImplantDefinition def = pack.implant(inst).orElse(null);
            if (def == null || !evaluated.activeInstanceIds().contains(inst.instanceId())) {
                continue;
            }
            out.addAll(def.resourceUses().keySet());
            def.upkeep().ifPresent(upkeep -> out.add(upkeep.resource()));
            for (AbilityDefinition ability : def.abilities().values()) {
                out.addAll(ability.costs().keySet());
                ability.toggle().ifPresent(toggle -> out.addAll(toggle.drainPerTick().keySet()));
            }
        }
        return out;
    }
}
