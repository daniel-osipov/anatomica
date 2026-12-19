package io.github.danielosipov.anatomica.core.deficit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.condition.ConditionParser;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.SkinConfig;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DeficitJsonLoaderTest {
    static final AnatomicaId LEFT = AnatomicaId.of("ex", "left_hand_missing");
    static final AnatomicaId BOTH = AnatomicaId.of("ex", "both_hands_missing");

    static NamedJson named(String src, String json) {
        return new NamedJson(src, JsonParser.parseString(json).getAsJsonObject());
    }

    static Map<AnatomicaId, DeficitDefinition> load(Map<AnatomicaId, NamedJson> files, List<NamedJson> patches,
            List<String> errors) {
        return DeficitJsonLoader.load(files, patches, new ConditionParser(ConditionTypeRegistry.staticBuiltIns()),
                new EffectParser(EffectTypeRegistry.builtIns(), EffectParser.Options.ACCEPT_ALL,
                        Set.copyOf(CoreIds.DEFAULT_FUNCTION_IDS), errors::add),
                errors::add);
    }

    @Test
    void parsesConditionPriorityReplacesConsequencesAndGenericEffects() {
        Map<AnatomicaId, NamedJson> files = new LinkedHashMap<>();
        files.put(BOTH, named("ex:deficit/both_hands_missing.json", """
                {"condition":{"type":"anatomica:functions_missing",
                              "functions":["anatomica:left_hand","anatomica:right_hand"]},
                 "priority":10,"replaces":["ex:left_hand_missing"],
                 "effects":{
                   "armless":{"type":"anatomica:armless","headbutt_damage":1.0,"mouth_slot":0},
                   "slow":{"type":"anatomica:attribute_modifier","attribute":"minecraft:player.block_break_speed",
                           "amount":-0.5,"operation":"add_multiplied_total"},
                   "lock":{"type":"anatomica:lock_slot","slots":["legs","feet"]},
                   "hand":{"type":"anatomica:missing_hand","side":"left"},
                   "bow":{"type":"anatomica:block_two_handed"},
                   "walk":{"type":"anatomica:locomotion","profile":"both_legs_missing"},
                   "food":{"type":"anatomica:no_nutrition","block_eating":true},
                   "eyes":{"type":"anatomica:sight_loss","side":"both"},
                   "ears":{"type":"anatomica:hearing_loss","side":"left"},
                   "vital":{"type":"anatomica:lethal","grace_ticks":100},
                   "vital2":{"type":"anatomica:lethal"}}}"""));
        List<String> errors = new ArrayList<>();

        DeficitDefinition def = load(files, List.of(), errors).get(BOTH);

        assertTrue(errors.isEmpty(), errors.toString());
        assertEquals(10, def.priority());
        assertEquals(Set.of(LEFT), def.replaces());
        assertEquals(new DeficitConsequence.Armless(1.0F, 0), def.consequences().get("armless"));
        assertEquals(new DeficitConsequence.LockSlot(Set.of(DeficitConsequence.EquipmentSlot.LEGS,
                DeficitConsequence.EquipmentSlot.FEET)), def.consequences().get("lock"));
        assertEquals(new DeficitConsequence.MissingHand(DeficitConsequence.Side.LEFT), def.consequences().get("hand"));
        assertEquals(new DeficitConsequence.BlockTwoHanded(CoreIds.id("two_handed")), def.consequences().get("bow"));
        assertEquals(new DeficitConsequence.Locomotion(DeficitConsequence.LocomotionProfile.BOTH_LEGS_MISSING),
                def.consequences().get("walk"));
        assertEquals(new DeficitConsequence.NoNutrition(true), def.consequences().get("food"));
        assertEquals(new DeficitConsequence.SightLoss(DeficitConsequence.Side.BOTH), def.consequences().get("eyes"));
        assertEquals(new DeficitConsequence.HearingLoss(DeficitConsequence.Side.LEFT), def.consequences().get("ears"));
        assertEquals(new DeficitConsequence.Lethal(OptionalLong.of(100)), def.consequences().get("vital"));
        assertEquals(new DeficitConsequence.Lethal(OptionalLong.empty()), def.consequences().get("vital2"));
        assertEquals(Set.of("slow"), def.effects().attributeModifiers().keySet());
        assertEquals(10, def.consequences().size());
    }

    @Test
    void patchesMergeObjectsAndListOperations() {
        Map<AnatomicaId, NamedJson> files = new LinkedHashMap<>();
        files.put(LEFT, named("ex:deficit/left.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:left_hand"]},
                 "effects":{"hand":{"type":"anatomica:missing_hand","side":"left"}}}"""));
        files.put(BOTH, named("ex:deficit/both.json", """
                {"condition":{"type":"anatomica:functions_missing",
                              "functions":["anatomica:left_hand","anatomica:right_hand"]},
                 "replaces":["ex:left_hand_missing"]}"""));
        List<NamedJson> patches = List.of(
                named("pack:deficit_patches/left.json", """
                        {"target":"ex:left_hand_missing","priority":3,"effects":{"hand":null,
                          "slow":{"type":"anatomica:attribute_modifier","attribute":"minecraft:generic.movement_speed",
                                  "amount":-0.1,"operation":"add_multiplied_total"}}}"""),
                named("pack:deficit_patches/both.json", """
                        {"target":"ex:both_hands_missing","replaces":{"$add":["ex:right_hand_missing"]}}"""));
        List<String> errors = new ArrayList<>();

        Map<AnatomicaId, DeficitDefinition> defs = load(files, patches, errors);

        assertTrue(errors.isEmpty(), errors.toString());
        assertEquals(3, defs.get(LEFT).priority());
        assertTrue(defs.get(LEFT).consequences().isEmpty(), "null removes the keyed block");
        assertEquals(Set.of("slow"), defs.get(LEFT).effects().attributeModifiers().keySet());
        assertEquals(Set.of(LEFT, AnatomicaId.of("ex", "right_hand_missing")), defs.get(BOTH).replaces());
        assertEquals(0, defs.get(BOTH).priority(), "priority defaults to 0");
    }

    @Test
    void invalidRulesAreSkippedNamingFileAndField() {
        Map<AnatomicaId, NamedJson> files = new LinkedHashMap<>();
        files.put(AnatomicaId.of("ex", "no_condition"), named("ex:deficit/no_condition.json", "{}"));
        files.put(AnatomicaId.of("ex", "clock"), named("ex:deficit/clock.json", """
                {"condition":{"type":"anatomica:cooldown","since":"last_procedure","clock":"world_time","ticks":5}}"""));
        files.put(AnatomicaId.of("ex", "function"), named("ex:deficit/function.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:circulation"]},
                 "effects":{"f":{"type":"anatomica:provides_function","function":"anatomica:circulation"}}}"""));
        files.put(AnatomicaId.of("ex", "hook"), named("ex:deficit/hook.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:circulation"]},
                 "effects":{"h":{"type":"anatomica:on_tick","interval":20,"actions":{}}}}"""));
        files.put(AnatomicaId.of("ex", "side"), named("ex:deficit/side.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:left_sight"]},
                 "effects":{"s":{"type":"anatomica:sight_loss","side":"up"}}}"""));
        files.put(AnatomicaId.of("ex", "grace"), named("ex:deficit/grace.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:circulation"]},
                 "effects":{"v":{"type":"anatomica:lethal","grace_ticks":0}}}"""));
        files.put(AnatomicaId.of("ex", "unknown"), named("ex:deficit/unknown.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:circulation"]},
                 "effects":{"u":{"type":"ex:custom_thing"}}}"""));
        List<String> errors = new ArrayList<>();

        Map<AnatomicaId, DeficitDefinition> defs = load(files, List.of(), errors);

        assertTrue(defs.isEmpty(), "every rule is invalid: " + defs.keySet());
        assertEquals(7, errors.size(), errors.toString());
        String all = String.join("\n", errors);
        for (String expected : List.of("no_condition.json", "condition", "anatomica:cooldown", "effects.f",
                "effects.h", "effects.s.side", "effects.v.grace_ticks", "effects.u")) {
            assertTrue(all.contains(expected), "missing '" + expected + "' in:\n" + all);
        }
    }

    @Test
    void vitalIsExplicitOrImpliedByLethal() {
        Map<AnatomicaId, NamedJson> files = new LinkedHashMap<>();
        files.put(AnatomicaId.of("ex", "explicit"), named("ex:deficit/explicit.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:respiration"]},
                 "vital":true}"""));
        files.put(AnatomicaId.of("ex", "lethal"), named("ex:deficit/lethal.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:circulation"]},
                 "effects":{"v":{"type":"anatomica:lethal"}}}"""));
        files.put(LEFT, named("ex:deficit/left.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:left_hand"]}}"""));
        List<String> errors = new ArrayList<>();

        Map<AnatomicaId, DeficitDefinition> defs = load(files, List.of(), errors);

        assertTrue(errors.isEmpty(), errors.toString());
        assertTrue(defs.get(AnatomicaId.of("ex", "explicit")).vital());
        assertTrue(defs.get(AnatomicaId.of("ex", "lethal")).vital(), "a lethal block implies vital");
        assertFalse(defs.get(LEFT).vital(), "vital defaults to false");
    }

    @Test
    void parsesNoBreathingWithDefaults() {
        Map<AnatomicaId, NamedJson> files = new LinkedHashMap<>();
        files.put(AnatomicaId.of("ex", "plain"), named("ex:deficit/plain.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:respiration"]},
                 "effects":{"b":{"type":"anatomica:no_breathing"}}}"""));
        files.put(AnatomicaId.of("ex", "tuned"), named("ex:deficit/tuned.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:respiration"]},
                 "effects":{"b":{"type":"anatomica:no_breathing","damage":3.5,"respect_water_breathing":false}}}"""));
        List<String> errors = new ArrayList<>();

        Map<AnatomicaId, DeficitDefinition> defs = load(files, List.of(), errors);

        assertTrue(errors.isEmpty(), errors.toString());
        assertEquals(new DeficitConsequence.NoBreathing(OptionalDouble.empty(), true),
                defs.get(AnatomicaId.of("ex", "plain")).consequences().get("b"));
        assertEquals(new DeficitConsequence.NoBreathing(OptionalDouble.of(3.5), false),
                defs.get(AnatomicaId.of("ex", "tuned")).consequences().get("b"));
        assertFalse(defs.get(AnatomicaId.of("ex", "plain")).vital(), "no_breathing alone is not vital");
    }

    @Test
    void invalidVitalAndNoBreathingAreReported() {
        Map<AnatomicaId, NamedJson> files = new LinkedHashMap<>();
        files.put(AnatomicaId.of("ex", "vital"), named("ex:deficit/vital.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:respiration"]},
                 "vital":"yes"}"""));
        files.put(AnatomicaId.of("ex", "damage"), named("ex:deficit/damage.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:respiration"]},
                 "effects":{"b":{"type":"anatomica:no_breathing","damage":0}}}"""));
        files.put(AnatomicaId.of("ex", "water"), named("ex:deficit/water.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:respiration"]},
                 "effects":{"b":{"type":"anatomica:no_breathing","respect_water_breathing":1}}}"""));
        List<String> errors = new ArrayList<>();

        Map<AnatomicaId, DeficitDefinition> defs = load(files, List.of(), errors);

        assertTrue(defs.isEmpty(), defs.keySet().toString());
        String all = String.join("\n", errors);
        for (String expected : List.of("vital.json", "effects.b.damage", "effects.b.respect_water_breathing")) {
            assertTrue(all.contains(expected), "missing '" + expected + "' in:\n" + all);
        }
    }

    @Test
    void definitionIsInstanceOfRecord() {
        Map<AnatomicaId, NamedJson> files = Map.of(LEFT, named("ex:deficit/left.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:left_hand"]}}"""));
        assertInstanceOf(DeficitDefinition.class, load(files, List.of(), new ArrayList<>()).get(LEFT));
    }

    @Test
    void damageTakenOverridesTheModelDefaultsFieldByField() {
        Map<AnatomicaId, NamedJson> files = new LinkedHashMap<>();
        files.put(LEFT, named("ex:deficit/thin.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:integument"]},
                 "effects":{"burn":{"type":"anatomica:damage_taken","scale":3,
                                    "damage_types":["#minecraft:is_fire","minecraft:cactus"]},
                            "all":{"type":"anatomica:damage_taken","except_damage_types":[]}}}"""));
        List<String> errors = new ArrayList<>();
        DeficitDefinition def = load(files, List.of(), errors).get(LEFT);
        assertTrue(errors.isEmpty(), errors.toString());

        SkinConfig defaults = new SkinConfig(2.0, List.of(), List.of("#minecraft:bypasses_armor"));
        assertEquals(new SkinConfig(3.0, List.of("#minecraft:is_fire", "minecraft:cactus"),
                List.of("#minecraft:bypasses_armor")),
                assertInstanceOf(DeficitConsequence.DamageTaken.class, def.consequences().get("burn")).resolve(defaults));
        assertEquals(new SkinConfig(2.0, List.of(), List.of()),
                assertInstanceOf(DeficitConsequence.DamageTaken.class, def.consequences().get("all")).resolve(defaults),
                "an empty list is an override, not a missing value");

        files.put(LEFT, named("ex:deficit/bad.json", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:integument"]},
                 "effects":{"burn":{"type":"anatomica:damage_taken","scale":-1}}}"""));
        assertTrue(load(files, List.of(), errors).isEmpty());
        assertTrue(errors.getLast().contains("effects.burn.scale"), errors.toString());
    }
}
