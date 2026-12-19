package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.RenderBone;
import io.github.danielosipov.anatomica.core.condition.ConditionParser;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.death.OnDeath;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceJsonLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ClientDataPackTest {
    private static final AnatomicaDataPack DEFAULT = AnatomicaDataPack.builtInDefault();
    private static final AnatomicaId ARM_MOUNT = AnatomicaId.parse("ex:arm_mount");
    private static final AnatomicaId ENERGY = AnatomicaId.parse("ex:energy");
    private static final AnatomicaId ARM = AnatomicaId.parse("ex:cyber_arm");

    private static NamedJson named(String source, String json) {
        return new NamedJson(source, JsonParser.parseString(json).getAsJsonObject());
    }

    /** A server pack with one implant using every server-only key (conditions, resources, maturation, on_death). */
    private static AnatomicaDataPack serverPack() {
        List<String> errors = new ArrayList<>();
        EffectParser effects = new EffectParser(EffectTypeRegistry.builtIns(), EffectParser.Options.ACCEPT_ALL,
                DEFAULT.schema().functions().keySet(), errors::add);
        Map<AnatomicaId, ResourceDefinition> resources = ResourceJsonLoader.load(Map.of(ENERGY, named("energy.json", """
                {"mode":"pool","base_max":20,"base_regen_per_tick":0.05}""")), List.of(), effects, errors::add);
        NamedJson arm = named("ex:cyber_arm", """
                { "kind": "replacement", "targets": ["anatomica:right_arm"], "custom_model_data": 7,
                  "conditions": { "type": "anatomica:cooldown", "since": "last_procedure", "clock": "play_time",
                    "ticks": 1200 },
                  "provided_slots": { "forearm": { "category": "ex:arm_mount" } },
                  "resources": { "ex:energy": { "drain_per_tick": 0.01 } },
                  "on_death": { "no_keep_inventory": "destroy" },
                  "visual": { "texture": "ex:textures/entity/arm.png", "arm_model": "wide", "outer_layer": false,
                    "cuboids": { "plate": { "from": [-3, -2, -2.5], "size": [4, 5, 5], "uv": [8, 4],
                      "texture": "ex:textures/entity/plate.png", "texture_size": [32, 16] } } },
                  "effects": {
                    "dash": { "type": "anatomica:active_ability", "input": "keybind", "cooldown": 40,
                      "costs": { "ex:energy": 4 },
                      "requirements": { "predicates": "ex:is_night" },
                      "actions": { "surge": { "type": "anatomica:apply_mob_effect", "effect": "minecraft:speed",
                        "duration": 20, "amplifier": 0 } } } } }""");
        ImplantJsonLoader.Result implants = ImplantJsonLoader.load(Map.of(ARM, arm), List.of(),
                new ImplantJsonLoader.Context(DEFAULT.schema(), Set.of(ARM_MOUNT),
                        new ConditionParser(ConditionTypeRegistry.builtIns()), effects, resources), errors::add);
        assertEquals(List.of(), errors, "Fixture must load");
        return DEFAULT.with(DatapackSections.SLOT_CATEGORIES, Set.of(ARM_MOUNT))
                .with(DatapackSections.IMPLANTS, implants.implants())
                .with(DatapackSections.RESOURCES, resources);
    }

    private static AnatomicaDataPack roundTrip(AnatomicaDataPack pack, List<String> warnings) {
        Map<String, JsonElement> entries = ClientDataPack.entries(pack);
        return ClientDataPack.fromEntries(entries, warnings::add);
    }

    @Test
    void schemaModelsCategoriesAndDeficitsSurviveTheProjection() {
        AnatomicaDataPack server = serverPack();
        List<String> warnings = new ArrayList<>();
        AnatomicaDataPack client = roundTrip(server, warnings);

        assertEquals(List.of(), warnings);
        assertEquals(server.schema().parts(), client.schema().parts());
        assertEquals(server.schema().functions(), client.schema().functions());
        assertEquals(RenderBone.HEAD, client.schema().part(CoreIds.LEFT_EYE).orElseThrow().renderBone());
        assertTrue(client.schema().part(CoreIds.LEFT_EYE).orElseThrow().guiMarker().isPresent(), "gui_marker synced");
        assertEquals(server.models(), client.models());
        assertEquals(server.slotCategories(), client.slotCategories());
        assertEquals(server.deficits().keySet(), client.deficits().keySet());
        assertEquals(server.deficits().get(AnatomicaId.parse("anatomica:left_hand_missing")).consequences(),
                client.deficits().get(AnatomicaId.parse("anatomica:left_hand_missing")).consequences());
        assertEquals(Map.of(), client.resources(), "Resources stay on the server");
    }

    @Test
    void implantsKeepClientFieldsAndDropServerOnlyOnes() {
        AnatomicaDataPack server = serverPack();
        ImplantDefinition s = server.implant(ARM).orElseThrow();
        ImplantDefinition c = roundTrip(server, new ArrayList<>()).implant(ARM).orElseThrow();

        assertEquals(s.kind(), c.kind());
        assertEquals(s.targets(), c.targets());
        assertEquals(s.providedSlots(), c.providedSlots());
        assertEquals(s.providedFunctions(), c.providedFunctions());
        assertEquals(EffectParser.withoutRequirements(s.effects()), c.effects(), "requirements are server-only");
        assertTrue(!s.effectSet().requirements("dash").isEmpty() && c.effectSet().requirements("dash").isEmpty());
        assertTrue(s.effects().getAsJsonObject("dash").has("requirements"), "the server definition is not mutated");
        assertEquals(s.customModelData(), c.customModelData());
        assertEquals(s.visual(), c.visual());
        assertEquals(s.effectSet().abilities().keySet(), c.effectSet().abilities().keySet());
        assertEquals(s.effectSet().abilities().values().iterator().next().costs(),
                c.effectSet().abilities().values().iterator().next().costs(), "Costs known without resources");

        assertTrue(s.condition().isPresent() && c.condition().isEmpty(), "Conditions are server-only");
        assertTrue(!s.resourceUses().isEmpty() && c.resourceUses().isEmpty(), "Resource uses are server-only");
        assertTrue(!s.onDeath().equals(OnDeath.DEFAULT) && c.onDeath().equals(OnDeath.DEFAULT), "on_death is server-only");
    }

    @Test
    void anUnparsableImplantIsDroppedWithAWarning() {
        Map<String, JsonElement> entries = ClientDataPack.entries(serverPack());
        entries.put("implant:ex:broken", JsonParser.parseString("{\"kind\": \"nonsense\"}"));
        List<String> warnings = new ArrayList<>();
        AnatomicaDataPack client = ClientDataPack.fromEntries(entries, warnings::add);

        assertTrue(client.implant(AnatomicaId.parse("ex:broken")).isEmpty());
        assertTrue(client.implant(ARM).isPresent());
        assertEquals(1, warnings.size(), "Warnings: " + warnings);
    }

    @Test
    void aMalformedModelOrCategoryEntryIsAValidationError() {
        String model = ClientDataPack.MODEL + ModelSections.ALL.getFirst().path();
        for (Map.Entry<String, String> broken : List.of(
                Map.entry(model, "{\"source\": \"x\"}"),
                Map.entry(model, "{\"source\": null, \"json\": {}}"),
                Map.entry(model, "{\"source\": {}, \"json\": {}}"),
                Map.entry(ClientDataPack.SLOT_CATEGORIES, "[{}]"))) {
            Map<String, JsonElement> entries = ClientDataPack.entries(serverPack());
            entries.put(broken.getKey(), JsonParser.parseString(broken.getValue()));
            assertThrows(DataValidationException.class, () -> ClientDataPack.fromEntries(entries, w -> { }),
                    broken::toString);
        }
    }
}
