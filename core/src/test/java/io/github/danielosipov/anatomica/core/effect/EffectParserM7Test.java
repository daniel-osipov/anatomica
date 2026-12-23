package io.github.danielosipov.anatomica.core.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.ability.AbilityDefinition;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** M7 effect JSON: requirements, the action set, damage hooks, lifecycle hooks, toggles, immunity, level values. */
class EffectParserM7Test {
    private static final AnatomicaId IMPLANT = AnatomicaId.of("ex", "eye");
    private static final AnatomicaId PLAY_SOUND = CoreIds.id("play_sound");

    private final List<String> warnings = new ArrayList<>();

    private EffectParser parser() {
        EffectTypeRegistry types = EffectTypeRegistry.builtIns()
                .with(PLAY_SOUND, (src, field, json) -> "sound:" + json.get("sound").getAsString());
        return new EffectParser(types, new EffectParser.Options(id -> true, id -> true, false,
                ConditionTypeRegistry.builtIns(), (src, field, json) -> "predicate:" + json),
                Set.of(CoreIds.LEFT_SIGHT), warnings::add);
    }

    private EffectSet implant(String raw) {
        return parser().parseImplantEffects("f.json", IMPLANT, json(raw));
    }

    private static JsonObject json(String raw) {
        return JsonParser.parseString(raw).getAsJsonObject();
    }

    @Test
    void requirementsCarryABodyConditionAndPredicates() {
        EffectSet set = implant("""
                {"nv":{"type":"anatomica:mob_effect","effect":"minecraft:night_vision","requirements":{
                   "body":{"type":"anatomica:function_present","function":"anatomica:left_sight"},
                   "predicates":["ex:is_night",{"condition":"minecraft:weather_check","raining":true}]}},
                 "plain":{"type":"anatomica:mob_effect","effect":"minecraft:speed"},
                 "one":{"type":"anatomica:on_jump","requirements":{"predicates":"ex:on_ground"}}}""");
        Requirements nv = set.requirements("nv");
        assertTrue(nv.body().isPresent());
        assertEquals(List.of("predicate:\"ex:is_night\"",
                "predicate:{\"condition\":\"minecraft:weather_check\",\"raining\":true}"), nv.predicates());
        assertTrue(set.requirements("plain").isEmpty());
        assertEquals(List.of("predicate:\"ex:on_ground\""), set.requirements("one").predicates());
    }

    @Test
    void providesFunctionTakesNoRequirements() {
        DataValidationException ex = assertThrows(DataValidationException.class, () -> implant("""
                {"sight":{"type":"anatomica:provides_function","function":"anatomica:left_sight",
                          "requirements":{"predicates":"ex:x"}}}"""));
        assertTrue(ex.getMessage().contains("requirements"));
    }

    @Test
    void parsesTheActionSetWithLevelValuesAndTargets() {
        EffectSet set = implant("""
                {"hit":{"type":"anatomica:on_attack","actions":{
                   "dmg":{"type":"anatomica:damage","amount":{"type":"linear","base":2,"per_level_above_first":1},
                          "damage_type":"minecraft:magic","target":"target"},
                   "heal":{"type":"anatomica:heal","amount":1},
                   "clean":{"type":"anatomica:remove_mob_effect","effects":["minecraft:poison","#ex:bad"]},
                   "air":{"type":"anatomica:air","amount":30,"mode":"set"},
                   "food":{"type":"anatomica:food","hunger":2,"saturation":0.5,"exhaustion":0},
                   "push":{"type":"anatomica:impulse","vector":[0,0.5,1],"relative_to":"look","scale":2,"target":"attacker"},
                   "fire":{"type":"anatomica:ignite","duration":3,"target":"target"},
                   "wet":{"type":"anatomica:extinguish"},
                   "fn":{"type":"anatomica:run_function","function":"ex:on_hit"},
                   "sound":{"type":"anatomica:play_sound","sound":"minecraft:block.anvil.land"},
                   "fx":{"type":"anatomica:apply_mob_effect","effect":"minecraft:speed",
                         "duration":{"type":"linear","base":20,"per_level_above_first":20},"amplifier":1}}}}""");
        Map<String, EffectAction> actions = set.hooks(EffectBlock.HookKind.ATTACK).get("hit").actions();
        EffectAction.Damage dmg = assertInstanceOf(EffectAction.Damage.class, actions.get("dmg"));
        assertEquals(3.0, dmg.amount().at(2));
        assertEquals(AnatomicaId.of("minecraft", "magic"), dmg.damageType());
        assertEquals(EffectAction.Target.TARGET, dmg.target());
        assertEquals(EffectAction.Target.SELF, assertInstanceOf(EffectAction.Heal.class, actions.get("heal")).target());
        assertEquals(List.of("minecraft:poison", "#ex:bad"),
                assertInstanceOf(EffectAction.RemoveMobEffect.class, actions.get("clean")).effects());
        assertTrue(assertInstanceOf(EffectAction.Air.class, actions.get("air")).set());
        assertEquals(2.0, assertInstanceOf(EffectAction.Food.class, actions.get("food")).hunger().at(1));
        EffectAction.Impulse push = assertInstanceOf(EffectAction.Impulse.class, actions.get("push"));
        assertEquals(List.of(0.0, 0.5, 1.0), List.of(push.x(), push.y(), push.z()));
        assertTrue(push.relativeToLook());
        assertEquals(EffectAction.Target.ATTACKER, push.target());
        assertEquals(3.0, assertInstanceOf(EffectAction.Ignite.class, actions.get("fire")).seconds().at(1));
        assertInstanceOf(EffectAction.Extinguish.class, actions.get("wet"));
        assertEquals(AnatomicaId.of("ex", "on_hit"),
                assertInstanceOf(EffectAction.RunFunction.class, actions.get("fn")).function());
        assertEquals("sound:minecraft:block.anvil.land",
                assertInstanceOf(EffectAction.Custom.class, actions.get("sound")).handle());
        assertEquals(40.0, assertInstanceOf(EffectAction.ApplyMobEffect.class, actions.get("fx")).duration().at(2));
    }

    @Test
    void rejectsBadActionParameters() {
        assertThrows(DataValidationException.class, () -> implant("""
                {"h":{"type":"anatomica:on_jump","actions":{"a":{"type":"anatomica:damage","amount":1}}}}"""));
        assertThrows(DataValidationException.class, () -> implant("""
                {"h":{"type":"anatomica:on_jump","actions":{"a":{"type":"anatomica:impulse","vector":[1,2]}}}}"""));
        assertThrows(DataValidationException.class, () -> implant("""
                {"h":{"type":"anatomica:on_jump","actions":{"a":{"type":"anatomica:air","amount":1,"mode":"swap"}}}}"""));
        assertThrows(DataValidationException.class, () -> implant("""
                {"h":{"type":"anatomica:on_jump","actions":{"a":{"type":"anatomica:heal","amount":1,"target":"nobody"}}}}"""));
    }

    @Test
    void damageHooksFilterByTypeAndIncomingHooksSetResults() {
        EffectSet set = implant("""
                {"burn":{"type":"anatomica:on_damage_taken","damage_types":["minecraft:in_fire","#minecraft:is_fire"]},
                 "plate":{"type":"anatomica:on_incoming_damage","damage_types":"#minecraft:is_projectile",
                          "scale":{"type":"linear","base":0.8,"per_level_above_first":-0.1},"add":-1,"reflect":0.25},
                 "dodge":{"type":"anatomica:on_incoming_damage","chance":0.1,"cancel":true}}""");
        assertEquals(List.of("minecraft:in_fire", "#minecraft:is_fire"),
                set.hooks(EffectBlock.HookKind.DAMAGE_TAKEN).get("burn").damageTypes());
        EffectBlock.Hook plate = set.hooks(EffectBlock.HookKind.INCOMING_DAMAGE).get("plate");
        assertEquals(List.of("#minecraft:is_projectile"), plate.damageTypes());
        EffectBlock.IncomingResult result = plate.result().orElseThrow();
        assertEquals(0.7, result.scale().orElseThrow().at(2), 1e-9);
        assertEquals(-1.0, result.add().orElseThrow().at(1));
        assertEquals(0.25, result.reflect().orElseThrow().at(1));
        assertFalse(result.cancel());
        assertTrue(set.hooks(EffectBlock.HookKind.INCOMING_DAMAGE).get("dodge").result().orElseThrow().cancel());
    }

    @Test
    void resultsAndDamageFiltersBelongToTheirHooks() {
        assertThrows(DataValidationException.class, () -> implant("""
                {"h":{"type":"anatomica:on_damage_taken","scale":0.5}}"""));
        assertThrows(DataValidationException.class, () -> implant("""
                {"h":{"type":"anatomica:on_jump","damage_types":["minecraft:fall"]}}"""));
    }

    @Test
    void lifecycleHooksAreImplantOnly() {
        EffectSet set = implant("""
                {"boot":{"type":"anatomica:on_install"},"bye":{"type":"anatomica:on_remove"},
                 "off":{"type":"anatomica:on_inactive"},"on":{"type":"anatomica:on_active"},
                 "again":{"type":"anatomica:on_respawn"}}""");
        assertEquals(Set.of("boot"), set.hooks(EffectBlock.HookKind.INSTALL).keySet());
        assertEquals(Set.of("again"), set.hooks(EffectBlock.HookKind.RESPAWN).keySet());
        assertThrows(DataValidationException.class, () -> parser().parseTierEffects("t.json", "effects",
                json("{\"boot\":{\"type\":\"anatomica:on_install\"}}")));
    }

    @Test
    void toggleAbilitiesControlOtherEffects() {
        EffectSet set = implant("""
                {"nv":{"type":"anatomica:mob_effect","effect":"minecraft:night_vision"},
                 "sight":{"type":"anatomica:provides_function","function":"anatomica:left_sight"},
                 "vision":{"type":"anatomica:active_ability","mode":"toggle","initially":"off","controls":["nv"],
                           "costs":{"ex:energy":5},"drain_per_tick":{"ex:energy":0.5},"cooldown":10}}""");
        AbilityDefinition vision = set.abilities().get(AnatomicaId.of("ex", "vision"));
        AbilityDefinition.Toggle toggle = vision.toggle().orElseThrow();
        assertFalse(toggle.initiallyOn());
        assertEquals(Set.of("nv"), toggle.controls());
        assertEquals(Map.of(AnatomicaId.of("ex", "energy"), 0.5), toggle.drainPerTick());
        assertEquals(10L, vision.cooldownTicks());
        assertTrue(implant("""
                {"t":{"type":"anatomica:active_ability","mode":"toggle"}}""").abilities().values().iterator().next()
                .toggle().orElseThrow().initiallyOn(), "toggles start on by default");
    }

    @Test
    void toggleControlsAreValidated() {
        for (String controls : List.of("[\"missing\"]", "[\"sight\"]", "[\"t\"]", "[\"other\"]")) {
            assertThrows(DataValidationException.class, () -> implant("""
                    {"sight":{"type":"anatomica:provides_function","function":"anatomica:left_sight"},
                     "other":{"type":"anatomica:active_ability","mode":"toggle"},
                     "t":{"type":"anatomica:active_ability","mode":"toggle","controls":%s}}""".formatted(controls)),
                    controls);
        }
        assertThrows(DataValidationException.class, () -> implant("""
                {"nv":{"type":"anatomica:mob_effect","effect":"minecraft:night_vision"},
                 "a":{"type":"anatomica:active_ability","controls":["nv"]}}"""), "only toggles control effects");
    }

    @Test
    void effectImmunityAndLevelValuedContinuousBlocks() {
        EffectSet set = implant("""
                {"immune":{"type":"anatomica:effect_immunity","effects":["minecraft:poison","#ex:toxins"]},
                 "dmg":{"type":"anatomica:attribute_modifier","attribute":"minecraft:generic.attack_damage",
                        "amount":{"type":"linear","base":1,"per_level_above_first":1},"operation":"add_value"},
                 "haste":{"type":"anatomica:mob_effect","effect":"minecraft:haste",
                          "amplifier":{"type":"lookup","values":[0,1],"fallback":2}}}""");
        assertEquals(List.of("minecraft:poison", "#ex:toxins"),
                assertInstanceOf(EffectBlock.EffectImmunity.class, set.blocks().get("immune")).effects());
        assertEquals(3.0, set.attributeModifiers().get("dmg").amount().at(3));
        assertEquals(2.0, set.mobEffects().get("haste").amplifier().at(5));
    }

    @Test
    void parsesConcealWithDefaultsAndRejectsAnEmptyOne() {
        EffectSet set = implant("""
                {"sleeve":{"type":"anatomica:conceal","implants":["ex:cyber_arm","#ex:mechanical"]},
                 "cloak":{"type":"anatomica:conceal","parts":["anatomica:left_arm","anatomica:skin"],"show_as":"hidden",
                          "requirements":{"predicates":"ex:is_night"}}}""");
        assertEquals(new EffectBlock.Conceal(List.of("ex:cyber_arm", "#ex:mechanical"), Set.of(),
                EffectBlock.ShowAs.NATURAL), set.blocks().get("sleeve"));
        assertEquals(new EffectBlock.Conceal(List.of(), Set.of(CoreIds.LEFT_ARM, CoreIds.SKIN),
                EffectBlock.ShowAs.HIDDEN), set.blocks().get("cloak"));
        assertFalse(set.requirements("cloak").isEmpty());

        assertTrue(assertThrows(DataValidationException.class, () -> implant("""
                {"c":{"type":"anatomica:conceal"}}""")).getMessage().contains("implants"));
        assertTrue(assertThrows(DataValidationException.class, () -> implant("""
                {"c":{"type":"anatomica:conceal","implants":"ex:a","show_as":"gone"}}""")).getMessage()
                .contains("show_as"));
    }

    @Test
    void anAbilityCanActOnRelease() {
        AbilityDefinition ability = implant("""
                {"hook":{"type":"anatomica:active_ability",
                         "actions":{"fire":{"type":"anatomica:heal","amount":1}},
                         "on_release":{"drop":{"type":"anatomica:heal","amount":2}}}}""")
                .abilities().values().iterator().next();
        assertEquals(Set.of("fire"), ability.actions().keySet());
        assertEquals(Set.of("drop"), ability.releaseActions().keySet());
        DataValidationException ex = assertThrows(DataValidationException.class, () -> implant("""
                {"t":{"type":"anatomica:active_ability","mode":"toggle","on_release":{}}}"""));
        assertTrue(ex.getMessage().contains("on_release"), ex.getMessage());
    }
}
