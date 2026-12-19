package io.github.danielosipov.anatomica.core.effect;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.JsonFields;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Readers for values that only effect blocks, actions and mob loadouts have. */
public final class EffectJson {
    private EffectJson() {}

    static Map<AnatomicaId, Double> positiveAmounts(JsonFields f, String key) {
        JsonFields amounts = f.objectOrEmpty(key);
        Map<AnatomicaId, Double> out = new LinkedHashMap<>();
        for (String id : amounts.json().keySet()) {
            out.put(JsonFields.parseId(f.source(), amounts.path(id), id), amounts.positive(id));
        }
        return out;
    }

    static LevelValue levelValue(JsonFields f, String key) {
        return LevelValue.parse(f.source(), f.path(key), f.json().get(key));
    }

    static LevelValue levelValue(JsonFields f, String key, double fallback) {
        return optionalLevelValue(f, key).orElseGet(() -> LevelValue.constant(fallback));
    }

    static Optional<LevelValue> optionalLevelValue(JsonFields f, String key) {
        return f.has(key) ? Optional.of(levelValue(f, key)) : Optional.empty();
    }

    /** Only part slots: an implant's slot needs its Instance ID, which a datapack cannot know. */
    public static SlotAddress.PartSlot partSlot(JsonFields f) {
        String raw = f.string("slot", "");
        if (f.check("slot", () -> SlotAddress.parse(raw)) instanceof SlotAddress.PartSlot slot) {
            return slot;
        }
        throw f.error("slot", "Expected a part slot like \"anatomica:torso#slot\", was '" + raw + "'");
    }
}
