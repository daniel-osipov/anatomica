package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.TestDatapack;
import io.github.danielosipov.anatomica.core.decay.DecayConfig;
import io.github.danielosipov.anatomica.core.procedure.ProcedureConfig;
import io.github.danielosipov.anatomica.core.procedure.TotemMode;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ModelConfigLoaderTest {
    private static JsonObject obj(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    @Test
    void parsesDecayConfigWithPerPartOverrideKindAndDefault() {
        DecayConfig decay = ModelConfigLoader.parseDecay("model/decay.json", obj("""
                { "schema_version": 1, "_assumption": "one day",
                  "default_ticks": 24000,
                  "kind_ticks": { "organ": 12000 },
                  "part_ticks": { "anatomica:heart": 6000 },
                  "biological_implant_ticks": 18000,
                  "decay_result": "minecraft:rotten_flesh",
                  "sweep_interval_ticks": 20,
                  "cooling_presets": { "cryo": 0.0, "cold": 0.1 } }"""));
        var schema = AnatomicaDataPack.builtInDefault().schema();

        assertEquals(6000L, decay.ticksFor(schema.part(CoreIds.HEART).orElseThrow()));
        assertEquals(12000L, decay.ticksFor(schema.part(CoreIds.LEFT_EYE).orElseThrow()));
        assertEquals(24000L, decay.ticksFor(schema.part(CoreIds.LEFT_ARM).orElseThrow()));
        assertEquals(18000L, decay.biologicalImplantTicks());
        assertEquals(AnatomicaId.parse("minecraft:rotten_flesh"), decay.decayResult());
        assertEquals(20, decay.sweepIntervalTicks());
        assertEquals(Map.of("cryo", 0.0, "cold", 0.1), decay.coolingPresets());
    }

    @Test
    void rejectsBadDecayValuesNamingTheField() {
        DataValidationException negative = assertThrows(DataValidationException.class, () -> ModelConfigLoader.parseDecay(
                "model/decay.json", obj("""
                { "schema_version": 1, "default_ticks": 100, "biological_implant_ticks": 1,
                  "decay_result": "minecraft:rotten_flesh", "sweep_interval_ticks": 20,
                  "part_ticks": { "anatomica:heart": -5 } }""")));
        assertTrue(negative.getMessage().contains("part_ticks.anatomica:heart"), negative.getMessage());

        DataValidationException rate = assertThrows(DataValidationException.class, () -> ModelConfigLoader.parseDecay(
                "model/decay.json", obj("""
                { "schema_version": 1, "default_ticks": 100, "biological_implant_ticks": 1,
                  "decay_result": "minecraft:rotten_flesh", "sweep_interval_ticks": 20,
                  "cooling_presets": { "cryo": -1 } }""")));
        assertTrue(rate.getMessage().contains("cooling_presets.cryo"), rate.getMessage());

        DataValidationException kind = assertThrows(DataValidationException.class, () -> ModelConfigLoader.parseDecay(
                "model/decay.json", obj("""
                { "schema_version": 1, "default_ticks": 100, "biological_implant_ticks": 1,
                  "decay_result": "minecraft:rotten_flesh", "sweep_interval_ticks": 0 }""")));
        assertTrue(kind.getMessage().contains("sweep_interval_ticks"), kind.getMessage());
    }

    @Test
    void parsesProcedureConfigAndRejectsUnknownTotemMode() {
        ProcedureConfig config = ModelConfigLoader.parseProcedure("model/procedure.json", obj("""
                { "schema_version": 1, "default_totem_mode": "survive_only", "vital_grace_ticks": 200 }"""));
        assertEquals(TotemMode.SURVIVE_ONLY, config.defaultTotemMode());
        assertEquals(200L, config.vitalGraceTicks());

        DataValidationException ex = assertThrows(DataValidationException.class, () -> ModelConfigLoader.parseProcedure(
                "model/procedure.json", obj("""
                { "schema_version": 1, "default_totem_mode": "resurrect", "vital_grace_ticks": 200 }""")));
        assertTrue(ex.getMessage().contains("default_totem_mode"), ex.getMessage());
    }

    @Test
    void bundledDefaultsLoadAndBrokenDatapackKeepsFallback() {
        AnatomicaDataPack builtIn = AnatomicaDataPack.builtInDefault();
        assertEquals(TotemMode.GUARANTEED_SUCCESS, builtIn.model(ModelSections.PROCEDURE).defaultTotemMode());
        assertTrue(builtIn.model(ModelSections.DECAY).defaultTicks() > 0);

        var errors = new java.util.ArrayList<String>();
        var input = TestDatapack.empty()
                .with("model/decay.json", new BodySchemaJsonLoader.NamedJson("anatomica:model/decay.json",
                        obj("{\"schema_version\":1}")));
        AnatomicaDataPack loaded = AnatomicaDataPackLoader.assemble(input, builtIn, errors::add).pack();
        assertEquals(builtIn.model(ModelSections.DECAY), loaded.model(ModelSections.DECAY));
        assertEquals(builtIn.model(ModelSections.PROCEDURE), loaded.model(ModelSections.PROCEDURE));
        assertTrue(errors.stream().anyMatch(e -> e.contains("anatomica:model/decay.json")), errors.toString());
    }
}
