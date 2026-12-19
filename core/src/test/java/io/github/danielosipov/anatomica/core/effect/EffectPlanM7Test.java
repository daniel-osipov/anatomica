package io.github.danielosipov.anatomica.core.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.TestDatapack;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.condition.ConditionContext;
import io.github.danielosipov.anatomica.core.condition.ConditionParser;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPackLoader;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import io.github.danielosipov.anatomica.core.data.ImplantJsonLoader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** M7 plan behavior: requirements, copy-count stacking, toggles, immunity, lifecycle hooks. */
class EffectPlanM7Test {
    static final AnatomicaId GATED = AnatomicaId.of("ex", "gated");
    static final AnatomicaId STACK = AnatomicaId.of("ex", "stack");
    static final AnatomicaId EACH = AnatomicaId.of("ex", "each");
    static final AnatomicaId LENS = AnatomicaId.of("ex", "lens");
    static final AnatomicaId SLEEVE = AnatomicaId.of("ex", "sleeve");
    static final UUID C1 = EffectPlanTest.C1;
    static final UUID C2 = EffectPlanTest.C2;
    static final UUID OWNER = EffectPlanTest.OWNER;
    static final String LINEAR = "{\"type\":\"linear\",\"base\":1,\"per_level_above_first\":1}";

    static AnatomicaDataPack pack() {
        Map<AnatomicaId, NamedJson> implants = new LinkedHashMap<>();
        implants.put(GATED, TestFixtures.named("gated", """
                {"kind":"extension","effects":{
                  "blind_only":{"type":"anatomica:attribute_modifier","attribute":"minecraft:generic.armor","amount":1,
                     "operation":"add_value","requirements":{"body":{"type":"anatomica:not","term":
                        {"type":"anatomica:function_present","function":"anatomica:left_sight"}}}},
                  "night":{"type":"anatomica:mob_effect","effect":"minecraft:night_vision",
                     "requirements":{"predicates":"ex:is_night"}},
                  "seeing":{"type":"anatomica:mob_effect","effect":"minecraft:speed",
                     "requirements":{"body":{"type":"anatomica:function_present","function":"anatomica:left_sight"}}},
                  "jump":{"type":"anatomica:on_jump","requirements":{"predicates":"ex:on_ground"}},
                  "boot":{"type":"anatomica:on_install"},
                  "immune":{"type":"anatomica:effect_immunity","effects":["minecraft:poison"]}}}"""));
        implants.put(STACK, TestFixtures.named("stack", """
                {"kind":"extension","stacking":"scaled","effects":{
                  "armor":{"type":"anatomica:attribute_modifier","attribute":"minecraft:generic.armor","amount":%s,
                           "operation":"add_value"},
                  "haste":{"type":"anatomica:mob_effect","effect":"minecraft:haste","amplifier":%s},
                  "hit":{"type":"anatomica:on_attack"}}}""".formatted(LINEAR, LINEAR)));
        implants.put(EACH, TestFixtures.named("each", """
                {"kind":"extension","effects":{
                  "armor":{"type":"anatomica:attribute_modifier","attribute":"minecraft:generic.armor","amount":%s,
                           "operation":"add_value"},
                  "hit":{"type":"anatomica:on_attack"}}}""".formatted(LINEAR)));
        implants.put(LENS, TestFixtures.named("lens", """
                {"kind":"extension","effects":{
                  "nv":{"type":"anatomica:mob_effect","effect":"minecraft:night_vision"},
                  "speed":{"type":"anatomica:mob_effect","effect":"minecraft:speed"},
                  "vision":{"type":"anatomica:active_ability","mode":"toggle","initially":"off","controls":["nv"]}}}"""));
        implants.put(SLEEVE, TestFixtures.named("sleeve", """
                {"kind":"extension","effects":{
                  "always":{"type":"anatomica:conceal","implants":"#ex:mechanical"},
                  "night":{"type":"anatomica:conceal","parts":["anatomica:left_arm"],"show_as":"hidden",
                           "requirements":{"predicates":"ex:is_night"}},
                  "skin":{"type":"anatomica:conceal","parts":["anatomica:skin"]},
                  "holo":{"type":"anatomica:active_ability","mode":"toggle","initially":"off","controls":["skin"]}}}"""));
        List<String> errors = new ArrayList<>();
        AnatomicaDataPack pack = AnatomicaDataPackLoader.assemble(TestDatapack.withBundledBody()
                        .with("anatomica/body_patches", AnatomicaId.of("ex", "patch"),
                                "{\"parts\":{\"anatomica:torso\":{\"slots\":{\"a\":{},\"b\":{}}}}}")
                        .with("anatomica/implant", implants),
                AnatomicaDataPack.builtInDefault(), AnatomicaDataPackLoader.Platform.BUILT_IN, errors::add, errors::add).pack();
        assertEquals(List.of(), errors);
        return pack;
    }

    static Requirements.Environment predicates(boolean holds) {
        return new Requirements.Environment(ConditionContext.Time.ZERO, p -> holds);
    }

    @Test
    void requirementsDropContinuousBlocksAndRideAlongOnHooks() {
        BodyState body = EffectPlanTest.body(EffectPlanTest.inst(C1, GATED, "a"));
        EffectPlan night = EffectPlan.of(pack(), OWNER, body, false, predicates(true));
        assertTrue(night.attributeModifiers().isEmpty(), "the body can see, so the blind-only modifier is off");
        assertEquals(Set.of(AnatomicaId.of("minecraft", "night_vision"), AnatomicaId.of("minecraft", "speed")),
                night.mobEffects().keySet());
        EffectPlan day = EffectPlan.of(pack(), OWNER, body, false, predicates(false));
        assertEquals(Set.of(AnatomicaId.of("minecraft", "speed")), day.mobEffects().keySet());
        EffectPlan.HookSource jump = day.hooks(EffectBlock.HookKind.JUMP).getFirst();
        assertFalse(jump.requirements().isEmpty(), "hooks are checked when they fire, not when planned");
        assertEquals(Optional.of(GATED), jump.implantId());
        assertTrue(day.hooks(EffectBlock.HookKind.INSTALL).isEmpty(), "lifecycle hooks run from the definition");
        assertEquals(List.of("minecraft:poison"), day.immunities());
    }

    @Test
    void scaledStackingAppliesOnceAtTheCopyCount() {
        BodyState body = EffectPlanTest.body(EffectPlanTest.inst(C1, STACK, "a"), EffectPlanTest.inst(C2, STACK, "b"));
        EffectPlan plan = EffectPlan.of(pack(), OWNER, body);
        assertEquals(Set.of("effect/" + C1 + "/armor"), plan.attributeModifiers().keySet());
        assertEquals(2.0, plan.attributeModifiers().get("effect/" + C1 + "/armor").amount());
        assertEquals(2, plan.mobEffects().get(AnatomicaId.of("minecraft", "haste")).amplifier());
        List<EffectPlan.HookSource> hits = plan.hooks(EffectBlock.HookKind.ATTACK);
        assertEquals(1, hits.size());
        assertEquals(2, hits.getFirst().level());
    }

    @Test
    void eachStackingAppliesEveryCopyAtTheCopyCount() {
        BodyState body = EffectPlanTest.body(EffectPlanTest.inst(C1, EACH, "a"), EffectPlanTest.inst(C2, EACH, "b"));
        EffectPlan plan = EffectPlan.of(pack(), OWNER, body);
        assertEquals(2, plan.attributeModifiers().size());
        plan.attributeModifiers().values().forEach(m -> assertEquals(2.0, m.amount()));
        assertEquals(2, plan.hooks(EffectBlock.HookKind.ATTACK).size());
        BodyState one = EffectPlanTest.body(EffectPlanTest.inst(C1, EACH, "a"));
        assertEquals(1.0, EffectPlan.of(pack(), OWNER, one).attributeModifiers().values().iterator().next().amount());
    }

    @Test
    void toggledOffEffectsAreSkippedWhileOthersStay() {
        ImplantInstanceRecord lens = EffectPlanTest.inst(C1, LENS, "a");
        EffectPlan off = EffectPlan.of(pack(), OWNER, EffectPlanTest.body(lens));
        assertEquals(Set.of(AnatomicaId.of("minecraft", "speed")), off.mobEffects().keySet());
        EffectPlan on = EffectPlan.of(pack(), OWNER,
                EffectPlanTest.body(lens.withToggles(Map.of(AnatomicaId.of("ex", "vision"), true))));
        assertEquals(Set.of(AnatomicaId.of("minecraft", "night_vision"), AnatomicaId.of("minecraft", "speed")),
                on.mobEffects().keySet());
    }

    @Test
    void scaledPerVariantCountsOnlyCopiesOfTheSameVariant() {
        AnatomicaId id = AnatomicaId.of("ex", "muscle");
        List<String> errors = new ArrayList<>();
        var defs = ImplantJsonLoader.load(Map.of(id, TestFixtures.named("m", """
                {"kind":"extension","stacking":"scaled_per_variant","effects":{
                  "armor":{"type":"anatomica:attribute_modifier","attribute":"minecraft:generic.armor",
                           "operation":"add_value","amount":%s}},
                  "variants":{"cheap":{}}}""".formatted(LINEAR))), List.of(), pack().schema(), Set.of(),
                new ConditionParser(
                        ConditionTypeRegistry.builtIns()), errors::add);
        assertEquals(List.of(), errors);
        AnatomicaDataPack pack = pack().with(DatapackSections.IMPLANTS, defs.implants());
        BodyState same = EffectPlanTest.body(EffectPlanTest.inst(C1, id, "a"), EffectPlanTest.inst(C2, id, "b"));
        BodyState mixed = EffectPlanTest.body(EffectPlanTest.inst(C1, id, "a"),
                EffectPlanTest.inst(C2, id, "b").toBuilder().variant(Optional.of("cheap")).build());
        assertEquals(Set.of("effect/" + C1 + "/armor"), EffectPlan.of(pack, OWNER, same).attributeModifiers().keySet());
        var split = EffectPlan.of(pack, OWNER, mixed).attributeModifiers();
        assertEquals(Set.of("effect/" + C1 + "/armor", "effect/" + C2 + "/armor"), split.keySet());
        assertEquals(split.get("effect/" + C1 + "/armor").amount(), split.get("effect/" + C2 + "/armor").amount());
        assertTrue(EffectPlan.of(pack, OWNER, same).attributeModifiers().get("effect/" + C1 + "/armor").amount()
                > split.get("effect/" + C1 + "/armor").amount(), "two equal copies reach level 2");
    }

    @Test
    void concealFollowsTogglesRequirementsAndInactiveReasons() {
        EffectBlock.Conceal always = new EffectBlock.Conceal(List.of("#ex:mechanical"), Set.of(), EffectBlock.ShowAs.NATURAL);
        EffectBlock.Conceal night = new EffectBlock.Conceal(List.of(), Set.of(CoreIds.LEFT_ARM), EffectBlock.ShowAs.HIDDEN);
        EffectBlock.Conceal skin = new EffectBlock.Conceal(List.of(), Set.of(CoreIds.SKIN), EffectBlock.ShowAs.NATURAL);
        ImplantInstanceRecord sleeve = EffectPlanTest.inst(C1, SLEEVE, "a");
        BodyState off = EffectPlanTest.body(sleeve);
        assertEquals(List.of(always, night), EffectPlan.of(pack(), OWNER, off, false, predicates(true)).conceals());
        assertEquals(List.of(always), EffectPlan.of(pack(), OWNER, off, false, predicates(false)).conceals());
        assertFalse(EffectPlan.of(pack(), OWNER, off, false, predicates(false)).isEmpty());

        BodyState on = EffectPlanTest.body(sleeve.withToggles(Map.of(AnatomicaId.of("ex", "holo"), true)));
        assertEquals(List.of(always, night, skin), EffectPlan.of(pack(), OWNER, on).conceals());
        BodyState disabled = EffectPlanTest.body(sleeve.withInactiveReasons(Map.of(CoreIds.DISABLED_REASON, 100L)));
        assertEquals(List.of(), EffectPlan.of(pack(), OWNER, disabled).conceals());
        assertEquals(List.of(), EffectPlan.of(pack(), OWNER, BodyState.empty()).conceals());
    }
}
