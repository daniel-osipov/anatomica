package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ModelConfigsTest {
    private final ModelConfigs builtIn = AnatomicaDataPack.builtInDefault().models();

    private static NamedJson json(String source, String text) {
        return new NamedJson(source, JsonParser.parseString(text).getAsJsonObject());
    }

    @Test
    void everyDeclaredSectionHasABundledDefault() {
        for (ModelSection<?> section : ModelSections.ALL) {
            assertTrue(builtIn.source(section).sourceName().endsWith(section.path()), section.path());
        }
        assertTrue(builtIn.get(ModelSections.DECAY).defaultTicks() > 0);
    }

    @Test
    void loadAppliesValidSectionsAndKeepsTheFallbackPerSection() {
        List<String> errors = new ArrayList<>();
        NamedJson decay = json("anatomica:model/decay.json",
                "{\"default_ticks\":6000,\"biological_implant_ticks\":100,"
                        + "\"decay_result\":\"minecraft:bone\",\"sweep_interval_ticks\":40}");
        NamedJson badProcedure = json("anatomica:model/procedure.json",
                "{\"default_totem_mode\":\"maybe\",\"vital_grace_ticks\":200}");

        ModelConfigs loaded = ModelConfigs.load(
                Map.of(ModelSections.DECAY, decay, ModelSections.PROCEDURE, badProcedure), builtIn, errors::add);

        assertEquals(6000L, loaded.get(ModelSections.DECAY).defaultTicks());
        assertSame(decay, loaded.source(ModelSections.DECAY), "the effective JSON is what was accepted");
        assertSame(builtIn.get(ModelSections.PROCEDURE), loaded.get(ModelSections.PROCEDURE));
        assertSame(builtIn.source(ModelSections.PROCEDURE), loaded.source(ModelSections.PROCEDURE),
                "a rejected file keeps the fallback's JSON too");
        assertSame(builtIn.get(ModelSections.HITBOX), loaded.get(ModelSections.HITBOX), "absent keeps fallback");
        assertEquals(List.of("Failed loading anatomica:model/procedure.json; keeping fallback: Invalid data in "
                + "'anatomica:model/procedure.json' at field 'default_totem_mode': Unknown totem mode 'maybe'"), errors);
    }

    @Test
    void parseRebuildsEqualConfigsFromTheEffectiveJson() {
        Map<ModelSection<?>, NamedJson> sources = new HashMap<>();
        ModelSections.ALL.forEach(s -> sources.put(s, builtIn.source(s)));
        ModelConfigs parsed = ModelConfigs.parse(sources);
        assertEquals(builtIn, parsed);
        for (ModelSection<?> section : ModelSections.ALL) {
            assertEquals(builtIn.get(section), parsed.get(section));
        }
    }

    @Test
    void parseIsStrict() {
        Map<ModelSection<?>, NamedJson> sources = new HashMap<>();
        ModelSections.ALL.forEach(s -> sources.put(s, builtIn.source(s)));
        sources.remove(ModelSections.HOPPING);
        assertThrows(IllegalArgumentException.class, () -> ModelConfigs.parse(sources));

        sources.put(ModelSections.HOPPING, builtIn.source(ModelSections.HOPPING));
        sources.put(ModelSections.DECAY, json("x", "{\"default_ticks\":-1}"));
        assertThrows(DataValidationException.class, () -> ModelConfigs.parse(sources));
    }

    @Test
    void sectionsAreIdentifiedByIdentity() {
        assertNotEquals(ModelSections.DECAY, new ModelSection<>(ModelSections.DECAY.path(), ModelConfigLoader::parseDecay));
    }
}
