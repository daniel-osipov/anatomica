package io.github.danielosipov.anatomica.core.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ResourceJsonLoaderTest {
    static final AnatomicaId CAPACITY = AnatomicaId.of("ex", "capacity");
    static final AnatomicaId ENERGY = AnatomicaId.of("ex", "energy");
    static final AnatomicaId BROKEN = AnatomicaId.of("ex", "broken");

    static NamedJson named(String src, String json) {
        return new NamedJson(src, JsonParser.parseString(json).getAsJsonObject());
    }

    @Test
    void loadsBothModesAppliesPatchesAndSkipsInvalidFilesWithField() {
        Map<AnatomicaId, NamedJson> files = new LinkedHashMap<>();
        files.put(CAPACITY, named("ex:resource/capacity.json", """
                {"mode":"allocation","base_max":6,"overflow_tiers":{
                  "strain":{"above":0,"effects":{"slow":{"type":"anatomica:attribute_modifier",
                    "attribute":"minecraft:generic.movement_speed","amount":-0.1,"operation":"add_multiplied_total"}}},
                  "psychosis":{"above":3,"effects":{}}}}"""));
        files.put(ENERGY, named("ex:resource/energy.json", """
                {"mode":"pool","base_max":20,"base_regen_per_tick":0.05}"""));
        files.put(BROKEN, named("ex:resource/broken.json", """
                {"mode":"pool","base_max":-1}"""));
        List<NamedJson> patches = List.of(named("pack:resource_patches/cap.json", """
                {"target":"ex:capacity","base_max":8}"""));
        List<String> errors = new ArrayList<>();

        Map<AnatomicaId, ResourceDefinition> defs = ResourceJsonLoader.load(files, patches,
                new EffectParser(EffectTypeRegistry.builtIns(), EffectParser.Options.ACCEPT_ALL, Set.of(), errors::add),
                errors::add);

        assertEquals(Set.of(CAPACITY, ENERGY), defs.keySet());
        ResourceDefinition.Allocation cap = assertInstanceOf(ResourceDefinition.Allocation.class, defs.get(CAPACITY));
        assertEquals(8.0, cap.baseMax());
        assertEquals(List.of("strain", "psychosis"), cap.tiers().stream().map(ResourceDefinition.OverflowTier::id).toList());
        assertEquals(1, cap.tiers().get(0).effects().attributeModifiers().size());
        ResourceDefinition.Pool energy = assertInstanceOf(ResourceDefinition.Pool.class, defs.get(ENERGY));
        assertEquals(0.05, energy.baseRegenPerTick());
        assertEquals(OptionalDouble.empty(), energy.initial());
        assertEquals(1, errors.size(), errors.toString());
        assertTrue(errors.get(0).contains("ex:resource/broken.json") && errors.get(0).contains("base_max"), errors.get(0));
    }

    @Test
    void tierOrderMustAscend() {
        List<String> errors = new ArrayList<>();
        Map<AnatomicaId, ResourceDefinition> defs = ResourceJsonLoader.load(Map.of(CAPACITY, named("c.json", """
                {"mode":"allocation","base_max":1,"overflow_tiers":{"b":{"above":3},"a":{"above":1}}}""")), List.of(),
                new EffectParser(EffectTypeRegistry.builtIns(), EffectParser.Options.ACCEPT_ALL, Set.of(), errors::add),
                errors::add);
        assertTrue(defs.isEmpty());
        assertTrue(errors.get(0).contains("overflow_tiers"), errors.toString());
    }
}
