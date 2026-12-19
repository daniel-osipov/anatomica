package io.github.danielosipov.anatomica.core.deficit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.data.SkinConfig;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DeficitEvaluatorTest {
    static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final AnatomicaId LEFT_EYE = AnatomicaId.of("ex", "left_eye_missing");
    static final AnatomicaId RIGHT_EYE = AnatomicaId.of("ex", "right_eye_missing");
    static final AnatomicaId BOTH_EYES = AnatomicaId.of("ex", "both_eyes_missing");
    static final AnatomicaId NO_HEART = AnatomicaId.of("ex", "no_circulation");
    static final AnatomicaId LEGLESS = AnatomicaId.of("ex", "both_legs_missing");
    static final AnatomicaId DIM = AnatomicaId.of("ex", "dim");

    static Map<AnatomicaId, DeficitDefinition> rules() {
        Map<AnatomicaId, NamedJson> files = new LinkedHashMap<>();
        files.put(LEFT_EYE, DeficitJsonLoaderTest.named("l", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:left_sight"]},
                 "effects":{"s":{"type":"anatomica:sight_loss","side":"left"}}}"""));
        files.put(RIGHT_EYE, DeficitJsonLoaderTest.named("r", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:right_sight"]},
                 "effects":{"s":{"type":"anatomica:sight_loss","side":"right"}}}"""));
        files.put(BOTH_EYES, DeficitJsonLoaderTest.named("b", """
                {"condition":{"type":"anatomica:functions_missing",
                              "functions":["anatomica:left_sight","anatomica:right_sight"]},
                 "priority":5,"replaces":["ex:left_eye_missing","ex:right_eye_missing"],
                 "effects":{"s":{"type":"anatomica:sight_loss","side":"both"}}}"""));
        files.put(DIM, DeficitJsonLoaderTest.named("d", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:left_sight"]},
                 "priority":5}"""));
        files.put(NO_HEART, DeficitJsonLoaderTest.named("h", """
                {"condition":{"type":"anatomica:functions_missing","functions":["anatomica:circulation"]},
                 "effects":{"v":{"type":"anatomica:lethal","grace_ticks":40}}}"""));
        files.put(LEGLESS, DeficitJsonLoaderTest.named("legs", """
                {"condition":{"type":"anatomica:functions_missing",
                              "functions":["anatomica:left_locomotion","anatomica:right_locomotion"]},
                 "effects":{"w":{"type":"anatomica:locomotion","profile":"both_legs_missing"},
                            "a":{"type":"anatomica:lock_slot","slots":["legs","feet"]}}}"""));
        List<String> errors = new ArrayList<>();
        Map<AnatomicaId, DeficitDefinition> defs = DeficitJsonLoaderTest.load(files, List.of(), errors);
        assertTrue(errors.isEmpty(), errors.toString());
        return defs;
    }

    static AnatomicaDataPack pack() {
        return AnatomicaDataPack.builtInDefault().with(DatapackSections.DEFICITS, rules());
    }

    static EvaluatedBody eval(BodyState state) {
        return BodyEvaluator.evaluate(state, pack(), OWNER);
    }

    static BodyState missing(AnatomicaId... parts) {
        BodyState state = BodyState.empty();
        for (AnatomicaId part : parts) {
            state = state.withPartState(AnatomicaDataPack.builtInDefault().schema(), part, CorePartState.MISSING);
        }
        return state;
    }

    @Test
    void replacingRuleSuppressesTheRulesItNames() {
        assertEquals(List.of(), List.copyOf(eval(BodyState.empty()).activeDeficits()));
        assertEquals(List.of(LEFT_EYE, DIM), List.copyOf(eval(missing(CoreIds.LEFT_EYE)).activeDeficits()),
                "priority 0 before 5");
        assertEquals(List.of(BOTH_EYES, DIM),
                List.copyOf(eval(missing(CoreIds.LEFT_EYE, CoreIds.RIGHT_EYE)).activeDeficits()),
                "both replaces the single-eye rules; ties ordered by ID");
    }

    @Test
    void leglessAppearanceFollowsTheLocomotionProfile() {
        assertFalse(eval(missing(CoreIds.LEFT_LEG)).appearance().legless());
        EvaluatedBody legless = eval(missing(CoreIds.LEFT_LEG, CoreIds.RIGHT_LEG));
        assertTrue(legless.appearance().legless());
        assertEquals(List.of(LEGLESS), List.copyOf(legless.activeDeficits()));
        AnatomicaDataPack withoutRule = pack().with(DatapackSections.DEFICITS, Map.of());
        assertFalse(BodyEvaluator.evaluate(missing(CoreIds.LEFT_LEG, CoreIds.RIGHT_LEG), withoutRule, OWNER)
                .appearance().legless(), "a datapack that removes the rule removes legless behaviour");
    }

    @Test
    void profileAggregatesActiveConsequences() {
        AnatomicaDataPack pack = pack();
        BodyState state = missing(CoreIds.LEFT_EYE, CoreIds.RIGHT_EYE, CoreIds.HEART, CoreIds.LEFT_LEG, CoreIds.RIGHT_LEG);
        DeficitProfile profile = DeficitProfile.of(pack.deficits(), BodyEvaluator.evaluate(state, pack, OWNER));

        assertTrue(profile.sightLost(DeficitConsequence.Side.LEFT));
        assertTrue(profile.sightLost(DeficitConsequence.Side.RIGHT));
        assertFalse(profile.hearingLost(DeficitConsequence.Side.LEFT));
        assertTrue(profile.legless());
        assertEquals(Set.of(DeficitConsequence.EquipmentSlot.LEGS, DeficitConsequence.EquipmentSlot.FEET),
                profile.lockedSlots());
        assertEquals(Map.of(NO_HEART, OptionalLong.of(40)), profile.lethal());
        assertTrue(profile.armless().isEmpty());
        assertTrue(DeficitProfile.NONE.lethal().isEmpty());
        assertFalse(DeficitProfile.NONE.legless());
    }

    @Test
    void bundledOneHandRulesLockTheOffhand() {
        AnatomicaDataPack pack = AnatomicaDataPack.builtInDefault();
        DeficitProfile oneHand = DeficitProfile.of(pack.deficits(),
                BodyEvaluator.evaluate(missing(CoreIds.RIGHT_ARM), pack, OWNER));
        assertEquals(Set.of(DeficitConsequence.EquipmentSlot.OFFHAND), oneHand.lockedSlots(), "Spec 9.3");
        DeficitProfile armless = DeficitProfile.of(pack.deficits(),
                BodyEvaluator.evaluate(missing(CoreIds.LEFT_ARM, CoreIds.RIGHT_ARM), pack, OWNER));
        assertEquals(Set.of(), armless.lockedSlots(), "Armless keeps the existing inventory (Spec 9.4)");
    }

    @Test
    void bundledLungsRuleDrownsInsteadOfAGraceTimer() {
        AnatomicaDataPack pack = AnatomicaDataPack.builtInDefault();
        DeficitProfile noLungs = DeficitProfile.of(pack.deficits(),
                BodyEvaluator.evaluate(missing(CoreIds.LUNGS), pack, OWNER));
        assertEquals(Optional.of(new DeficitConsequence.NoBreathing(OptionalDouble.empty(), true)),
                noLungs.noBreathing(), "Spec 9.14");
        assertTrue(noLungs.lethal().isEmpty(), "missing lungs no longer start a grace timer");
        assertTrue(DeficitProfile.NONE.noBreathing().isEmpty());
        assertTrue(pack.deficits().get(CoreIds.id("no_respiration")).vital(), "Spec 9.1");
        assertTrue(pack.deficits().get(CoreIds.id("no_circulation")).vital(), "Spec 9.1");
        assertFalse(pack.deficits().get(CoreIds.id("no_digestion")).vital());
    }

    @Test
    void bundledSkinRuleRaisesDamageTaken() {
        AnatomicaDataPack pack = AnatomicaDataPack.builtInDefault();
        DeficitProfile skinless = DeficitProfile.of(pack.deficits(),
                BodyEvaluator.evaluate(missing(CoreIds.SKIN), pack, OWNER));
        assertEquals(1, skinless.damageTaken().size(), "Spec 9.13");
        SkinConfig rule = skinless.damageTaken().getFirst().resolve(pack.model(ModelSections.SKIN));
        assertEquals(2.0, rule.damageScale(), 1e-9);
        assertEquals(List.of(), rule.damageTypes());
        assertEquals(List.of("#minecraft:bypasses_armor"), rule.exceptDamageTypes());
        assertFalse(pack.deficits().get(CoreIds.id("no_skin")).vital(), "not lethal");
        assertTrue(DeficitProfile.NONE.damageTaken().isEmpty());
        assertTrue(DeficitProfile.of(pack.deficits(), BodyEvaluator.evaluate(BodyState.empty(), pack, OWNER)).isEmpty(),
                "a natural body has its skin");
    }
}
