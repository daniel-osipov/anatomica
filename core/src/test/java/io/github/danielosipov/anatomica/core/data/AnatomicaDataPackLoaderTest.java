package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.TestDatapack;
import io.github.danielosipov.anatomica.core.body.HitboxConfig;
import io.github.danielosipov.anatomica.core.body.HoppingConfig;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPackLoader.LoadedDatapack;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AnatomicaDataPackLoaderTest {

    @Test
    void loadsCanonicalBuiltInDefaultDirectlyFromShippedJsonResources() {
        AnatomicaDataPack pack = AnatomicaDataPack.builtInDefault();

        assertEquals(18, pack.schema().parts().size());
        assertEquals(12, pack.schema().functions().size());
        assertTrue(pack.schema().functions().containsKey(CoreIds.CIRCULATION));

        HitboxConfig hitbox = pack.model(ModelSections.HITBOX);
        assertEquals(-0.6875F, hitbox.leglessModelYOffset(), 1e-6F);
        assertEquals(1.125F, hitbox.dimensionsForPose("standing").height(), 1e-6F);
        assertEquals(0.95F, hitbox.dimensionsForPose("standing").eyeHeight(), 1e-6F);

        HoppingConfig hopping = pack.model(ModelSections.HOPPING);
        assertEquals(-0.35, hopping.oneLegMissing().movementSpeedMultiplier(), 1e-6);
        assertEquals(0.22, hopping.bothLegsMissing().hopForwardImpulse(), 1e-6);
    }

    @Test
    void assembleAppliesPatchesAndFallsBackPerSectionOnValidationErrors() {
        AnatomicaDataPack fallback = AnatomicaDataPack.builtInDefault();
        List<String> errors = new ArrayList<>();

        Map<AnatomicaId, NamedJson> functions = new LinkedHashMap<>();
        for (AnatomicaId fn : CoreIds.DEFAULT_FUNCTION_IDS) {
            functions.put(fn, new NamedJson(fn + ".json",
                    new JsonObject()));
        }
        NamedJson baseBody = new NamedJson("anatomica:anatomica/body/default.json", JsonParser.parseString("""
                {
                  "parts": {
                    "anatomica:left_arm": {
                      "kind": "limb", "side": "left", "removable": true, "replaceable": true, "visible": true,
                      "default_functions": ["anatomica:left_hand", "anatomica:integument"]
                    }
                  }
                }
                """).getAsJsonObject());
        NamedJson validPatch = new NamedJson("mod:patch.json", JsonParser.parseString("""
                {
                  "parts": {
                    "mod:tail": {
                      "kind": "limb", "side": "none", "removable": true, "replaceable": true, "visible": true,
                      "default_functions": []
                    }
                  }
                }
                """).getAsJsonObject());
        NamedJson badHitbox = new NamedJson("bad/hitbox.json",
                JsonParser.parseString("{\"legless\":{\"model_y_offset\":-0.5,\"poses\":{}}}").getAsJsonObject());
        NamedJson validHopping = new NamedJson("ok/hopping.json", JsonParser.parseString("""
                {
                  "one_leg_missing": {"movement_speed_multiplier": -0.25, "allow_sprint": true},
                  "both_legs_missing": {"movement_speed_multiplier": -0.5, "jump_strength_multiplier": -0.2, "hop_forward_impulse": 0.3, "allow_sprint": false}
                }
                """).getAsJsonObject());

        LoadedDatapack loaded = AnatomicaDataPackLoader.assemble(
                TestDatapack.empty()
                        .with("anatomica/function", functions)
                        .with("anatomica/body/default.json", baseBody)
                        .with("anatomica/body_patches", Map.of(AnatomicaId.parse("mod:patch"), validPatch))
                        .with("model/hitbox.json", badHitbox)
                        .with("model/hopping.json", validHopping),
                fallback,
                errors::add
        );

        assertEquals(1, loaded.patchCount());
        assertTrue(loaded.pack().schema().part(AnatomicaId.parse("mod:tail")).isPresent());
        assertSame(fallback.model(ModelSections.HITBOX), loaded.pack().model(ModelSections.HITBOX), "Invalid hitbox should keep fallback");
        assertEquals(0.3, loaded.pack().model(ModelSections.HOPPING).bothLegsMissing().hopForwardImpulse(), 1e-6);
        assertEquals(1, errors.size());
        assertTrue(errors.getFirst().contains("bad/hitbox.json"));

        // Missing base body + invalid hopping keeps previous schema & hopping fallback
        errors.clear();
        NamedJson badHopping = new NamedJson("bad/hopping.json", JsonParser.parseString("{}").getAsJsonObject());
        LoadedDatapack missingBase = AnatomicaDataPackLoader.assemble(
                TestDatapack.empty().with("anatomica/function", functions).with("model/hopping.json", badHopping),
                fallback,
                errors::add
        );
        assertSame(fallback.schema(), missingBase.pack().schema());
        assertSame(fallback.model(ModelSections.HITBOX), missingBase.pack().model(ModelSections.HITBOX));
        assertSame(fallback.model(ModelSections.HOPPING), missingBase.pack().model(ModelSections.HOPPING));
        assertEquals(2, errors.size());
    }

    @Test
    void warnsWhenNoBodyPartProvidesIntegument() {
        String skin = "\"anatomica:skin\": {\"kind\": \"organ\", \"side\": \"none\", \"removable\": true, "
                + "\"replaceable\": true, \"visible\": false, \"default_functions\": [%s]}";

        List<String> warnings = bodyWarnings("{\"parts\": {" + skin.formatted("") + "}}");
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.getFirst().contains("anatomica:integument"), warnings.getFirst());
        assertTrue(warnings.getFirst().contains("old_pack/default.json"), warnings.getFirst());

        assertEquals(List.of(), bodyWarnings("{\"parts\": {" + skin.formatted("\"anatomica:integument\"") + "}}"));
    }

    private static List<String> bodyWarnings(String body) {
        Map<AnatomicaId, NamedJson> functions = new LinkedHashMap<>();
        CoreIds.DEFAULT_FUNCTION_IDS.forEach(fn -> functions.put(fn, new NamedJson(fn + ".json", new JsonObject())));
        List<String> warnings = new ArrayList<>();
        AnatomicaDataPackLoader.assemble(
                TestDatapack.empty().with("anatomica/function", functions).with("anatomica/body/default.json",
                        new NamedJson("old_pack/default.json", JsonParser.parseString(body).getAsJsonObject())),
                AnatomicaDataPack.builtInDefault(), warnings::add);
        return warnings;
    }

    @Test
    void assemblesImplantsAndSlotCategoriesAgainstTheNewSchemaWithCustomConditionTypes() {
        AnatomicaDataPack fallback = AnatomicaDataPack.builtInDefault();
        AnatomicaId customType = AnatomicaId.parse("ex:moon_phase");
        var registry = io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry.builtIns()
                .with(customType, (src, field, json, parser) -> new io.github.danielosipov.anatomica.core.condition.Condition() {
                    @Override public AnatomicaId typeId() { return customType; }
                    @Override public boolean test(io.github.danielosipov.anatomica.core.condition.ConditionContext c) { return true; }
                });
        NamedJson tailPatch = new NamedJson("mod:tail_patch", JsonParser.parseString(
                "{\"parts\":{\"mod:tail\":{\"kind\":\"limb\",\"removable\":true,\"replaceable\":true}}}").getAsJsonObject());
        NamedJson tailBlade = new NamedJson("ex:tail_blade", JsonParser.parseString(
                "{\"kind\":\"replacement\",\"targets\":[\"mod:tail\"],\"conditions\":{\"type\":\"ex:moon_phase\"},"
                        + "\"provided_slots\":{\"tip\":{\"category\":\"ex:tail_mount\"}}}").getAsJsonObject());

        List<String> errors = new ArrayList<>();
        LoadedDatapack loaded = AnatomicaDataPackLoader.assemble(
                TestDatapack.withBundledBody()
                        .with("anatomica/body_patches", Map.of(AnatomicaId.parse("mod:tail_patch"), tailPatch))
                        .with("anatomica/slot_category", AnatomicaId.parse("ex:tail_mount"), "{}")
                        .with("anatomica/implant", Map.of(AnatomicaId.parse("ex:tail_blade"), tailBlade)),
                fallback,
                registry,
                errors::add);

        assertEquals(List.of(), errors);
        assertEquals(Set.of(AnatomicaId.parse("ex:tail_mount")), loaded.pack().slotCategories());
        assertTrue(loaded.pack().implant(AnatomicaId.parse("ex:tail_blade")).isPresent(),
                "Implants validate against the freshly patched schema, not the fallback");
        assertEquals(Set.of(AnatomicaId.parse("ex:tail_blade")), loaded.pack().knownImplantIds());
        assertTrue(AnatomicaDataPack.builtInDefault().implants().isEmpty(), "Library ships no implants");
    }

    @Test
    void assemblesResourcesAndValidatesImplantsAgainstThemWithPlatformChecks() {
        AnatomicaId energy = AnatomicaId.parse("ex:energy");
        AnatomicaId leap = AnatomicaId.parse("ex:leap");
        NamedJson energyJson = new NamedJson("ex:resource/energy.json", JsonParser.parseString(
                "{\"mode\":\"pool\",\"base_max\":10}").getAsJsonObject());
        NamedJson battery = new NamedJson("ex:implant/battery.json", JsonParser.parseString("""
                {"kind":"extension","resources":{"ex:energy":{"max_bonus":5}},
                 "effects":{"slash":{"type":"anatomica:attribute_modifier","attribute":"co:slash","amount":1,"operation":"add_value"},
                            "jump":{"type":"anatomica:active_ability","input":"mid_air_jump","costs":{"ex:energy":2},
                                    "actions":{"go":{"type":"ex:leap"}}}}}""").getAsJsonObject());
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        LoadedDatapack loaded = AnatomicaDataPackLoader.assemble(
                TestDatapack.withBundledBody()
                        .with("anatomica/implant", Map.of(AnatomicaId.parse("ex:battery"), battery))
                        .with("anatomica/resource", Map.of(energy, energyJson)),
                AnatomicaDataPack.builtInDefault(),
                new AnatomicaDataPackLoader.Platform(
                        io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry.builtIns(),
                        io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry.builtIns()
                                .with(leap, (src, field, json) -> "leap"),
                        new io.github.danielosipov.anatomica.core.effect.EffectParser.Options(
                                id -> !id.namespace().equals("co"), id -> true, false)),
                errors::add,
                warnings::add);

        assertEquals(List.of(), errors);
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(loaded.pack().resources().containsKey(energy));
        var def = loaded.pack().implant(AnatomicaId.parse("ex:battery")).orElseThrow();
        assertEquals(5.0, def.resourceUses().get(energy).maxBonus());
        assertTrue(def.effectSet().attributeModifiers().isEmpty());
        assertEquals(1, def.abilities().size());
    }

    @Test
    void builtInDefaultShipsTheFourteenStandardDeficitRules() {
        AnatomicaDataPack pack = AnatomicaDataPack.builtInDefault();
        assertEquals(CoreIds.DEFAULT_DEFICIT_IDS.size(), 15);
        assertEquals(Set.copyOf(CoreIds.DEFAULT_DEFICIT_IDS), pack.deficits().keySet());
        assertEquals(Set.of(CoreIds.id("left_eye_missing"), CoreIds.id("right_eye_missing")),
                pack.deficits().get(CoreIds.id("both_eyes_missing")).replaces());
    }

    @Test
    void assemblesDeficitsWithPatchesAndKeepsFallbackRulesWithoutDeficitInput() {
        AnatomicaId slowed = AnatomicaId.parse("ex:slowed");
        NamedJson slowedJson = new NamedJson("ex:deficit/slowed.json", JsonParser.parseString("""
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:left_hand"]},
                 "effects":{"two":{"type":"anatomica:block_two_handed"}}}""").getAsJsonObject());
        NamedJson brokenJson = new NamedJson("ex:deficit/broken.json", JsonParser.parseString("{}").getAsJsonObject());
        NamedJson patch = new NamedJson("pack:deficit_patches/slowed.json", JsonParser.parseString(
                "{\"target\":\"ex:slowed\",\"priority\":7}").getAsJsonObject());
        List<String> errors = new ArrayList<>();

        LoadedDatapack loaded = AnatomicaDataPackLoader.assemble(
                TestDatapack.withBundledBody()
                        .with("anatomica/deficit", Map.of(slowed, slowedJson, AnatomicaId.parse("ex:broken"), brokenJson))
                        .with("anatomica/deficit_patches", Map.of(AnatomicaId.parse("pack:slowed"), patch)),
                AnatomicaDataPack.builtInDefault(), errors::add);

        assertEquals(1, errors.size(), errors.toString());
        assertTrue(errors.getFirst().contains("broken.json"), errors.getFirst());
        assertEquals(Set.of(slowed), loaded.pack().deficits().keySet());
        assertEquals(7, loaded.pack().deficits().get(slowed).priority());

        LoadedDatapack withoutDeficits = AnatomicaDataPackLoader.assemble(
                TestDatapack.withBundledBody(),
                AnatomicaDataPack.builtInDefault(), errors::add);
        assertEquals(AnatomicaDataPack.builtInDefault().deficits().keySet(), withoutDeficits.pack().deficits().keySet());
    }

    @Test
    void corpseConfigIsBundledDisabledAndOrMergedFromDatapacks() {
        assertEquals(new io.github.danielosipov.anatomica.core.corpse.CorpseConfig(false, 72000L),
                AnatomicaDataPack.builtInDefault().corpse());
        Map<String, NamedJson> corpse = new LinkedHashMap<>();
        corpse.put("anatomica", new NamedJson("anatomica:anatomica/corpse.json",
                JsonParser.parseString("{\"enabled\":false,\"max_lifetime\":100}").getAsJsonObject()));
        corpse.put("marine", new NamedJson("marine:anatomica/corpse.json",
                JsonParser.parseString("{\"enabled\":true}").getAsJsonObject()));
        List<String> errors = new ArrayList<>();
        TestDatapack input = TestDatapack.withBundledBody().withPerNamespace("anatomica/corpse.json", corpse);

        LoadedDatapack loaded = AnatomicaDataPackLoader.assemble(input, AnatomicaDataPack.builtInDefault(), errors::add);

        assertEquals(List.of(), errors);
        assertTrue(loaded.pack().corpse().enabled());
        assertEquals(100L, loaded.pack().corpse().maxLifetimeTicks());
    }
}
