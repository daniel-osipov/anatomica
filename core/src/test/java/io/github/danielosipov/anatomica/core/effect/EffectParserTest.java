package io.github.danielosipov.anatomica.core.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.ability.AbilityDefinition;
import io.github.danielosipov.anatomica.core.ability.AbilityInput;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EffectParserTest {
    private static final AnatomicaId IMPLANT = AnatomicaId.of("ex", "cyber_arm");
    private static final AnatomicaId LEAP = AnatomicaId.of("ex", "leap");

    private final List<String> warnings = new ArrayList<>();

    private EffectParser parser(boolean lenient) {
        EffectTypeRegistry types = EffectTypeRegistry.builtIns()
                .with(LEAP, (src, field, json) -> "leap:" + json.get("strength").getAsDouble());
        return new EffectParser(types, new EffectParser.Options(
                id -> !id.namespace().equals("combat_overhaul"),
                id -> id.namespace().equals("minecraft"),
                lenient), Set.of(CoreIds.CIRCULATION), warnings::add);
    }

    private static JsonObject json(String raw) {
        return JsonParser.parseString(raw).getAsJsonObject();
    }

    @Test
    void parsesContinuousBlocksHooksAndAbilities() {
        EffectSet set = parser(false).parseImplantEffects("f.json", IMPLANT, json("""
                {"circ":{"type":"anatomica:provides_function","function":"anatomica:circulation"},
                 "dmg":{"type":"anatomica:attribute_modifier","attribute":"minecraft:generic.attack_damage",
                        "amount":2.5,"operation":"add_value"},
                 "slash":{"type":"anatomica:attribute_modifier","attribute":"combat_overhaul:slash_resistance",
                        "amount":1,"operation":"add_value"},
                 "nv":{"type":"anatomica:mob_effect","effect":"minecraft:night_vision"},
                 "regen":{"type":"anatomica:on_damage_taken","chance":0.5,"actions":{
                     "r":{"type":"anatomica:apply_mob_effect","effect":"minecraft:regeneration","duration":100}}},
                 "pulse":{"type":"anatomica:on_tick","interval":20,"actions":{
                     "d":{"type":"anatomica:disable","target":"tag","id":"ex:mechanical","select":"random","duration":40}}},
                 "overdrive":{"type":"anatomica:active_ability","input":"keybind","cooldown":200,
                     "costs":{"ex:energy":20},"actions":{
                       "leap":{"type":"ex:leap","strength":1.5},
                       "drain":{"type":"anatomica:resource_change","resource":"ex:energy","amount":-5}}}}"""));

        assertEquals(Set.of(CoreIds.CIRCULATION), set.providedFunctions());
        assertEquals(Set.of("dmg"), set.attributeModifiers().keySet(), "unknown external attribute is skipped");
        assertTrue(warnings.stream().anyMatch(w -> w.contains("combat_overhaul:slash_resistance") && w.contains("f.json")));
        assertEquals(EffectBlock.Operation.ADD_VALUE, set.attributeModifiers().get("dmg").operation());
        EffectBlock.MobEffect nv = set.mobEffects().get("nv");
        assertEquals(LevelValue.constant(0.0), nv.amplifier());

        EffectBlock.Hook regen = set.hooks(EffectBlock.HookKind.DAMAGE_TAKEN).get("regen");
        assertEquals(0.5, regen.chance());
        EffectAction.ApplyMobEffect apply = assertInstanceOf(EffectAction.ApplyMobEffect.class, regen.actions().get("r"));
        assertEquals(EffectAction.Target.SELF, apply.target());

        EffectBlock.Hook pulse = set.hooks(EffectBlock.HookKind.TICK).get("pulse");
        assertEquals(20, pulse.intervalTicks());
        EffectAction.Disable disable = assertInstanceOf(EffectAction.Disable.class, pulse.actions().get("d"));
        assertEquals(EffectAction.DisableTarget.TAG, disable.target());
        assertTrue(disable.random());

        AbilityDefinition ability = set.abilities().get(AnatomicaId.of("ex", "overdrive"));
        assertEquals(AbilityInput.KEYBIND, ability.input());
        assertEquals(200L, ability.cooldownTicks());
        assertEquals(Map.of(AnatomicaId.of("ex", "energy"), 20.0), ability.costs());
        EffectAction.Custom leap = assertInstanceOf(EffectAction.Custom.class, ability.actions().get("leap"));
        assertEquals("leap:1.5", leap.handle());
        assertEquals(LEAP, leap.typeId());
    }

    @Test
    void reportsInvalidPlacementAndValuesWithField() {
        EffectParser p = parser(false);
        DataValidationException top = assertThrows(DataValidationException.class, () -> p.parseImplantEffects("f.json", IMPLANT,
                json("{\"x\":{\"type\":\"anatomica:apply_mob_effect\",\"effect\":\"minecraft:speed\",\"duration\":5}}")));
        assertTrue(top.getMessage().contains("effects.x"), top.getMessage());

        assertThrows(DataValidationException.class, () -> p.parseImplantEffects("f.json", IMPLANT,
                json("{\"x\":{\"type\":\"anatomica:on_tick\",\"actions\":{}}}")), "on_tick needs interval");
        assertThrows(DataValidationException.class, () -> p.parseImplantEffects("f.json", IMPLANT,
                json("{\"x\":{\"type\":\"anatomica:on_jump\",\"chance\":1.5,\"actions\":{}}}")), "chance range");
        assertThrows(DataValidationException.class, () -> p.parseImplantEffects("f.json", IMPLANT,
                json("{\"x\":{\"type\":\"ex:unknown\"}}")), "unknown type");
        assertThrows(DataValidationException.class, () -> p.parseImplantEffects("f.json", IMPLANT,
                json("{\"Bad Key\":{\"type\":\"anatomica:mob_effect\",\"effect\":\"minecraft:speed\"}}")), "key chars");
        assertThrows(DataValidationException.class, () -> p.parseImplantEffects("f.json", IMPLANT,
                json("{\"x\":{\"type\":\"ex:leap\",\"strength\":1}}")), "custom actions only inside hooks");
        assertThrows(DataValidationException.class, () -> p.parseTierEffects("tier.json", "tiers.a",
                json("{\"x\":{\"type\":\"anatomica:provides_function\",\"function\":\"anatomica:circulation\"}}")),
                "tiers cannot provide functions");
    }

    @Test
    void lenientModeKeepsUnknownActionsOpaqueForClients() {
        EffectSet set = parser(true).parseImplantEffects("wire", IMPLANT, json("""
                {"a":{"type":"anatomica:active_ability","input":"double_sneak","actions":{
                    "x":{"type":"othermod:secret","foo":1}}}}"""));
        AbilityDefinition ability = set.abilities().get(AnatomicaId.of("ex", "a"));
        assertEquals(AbilityInput.DOUBLE_SNEAK, ability.input());
        assertInstanceOf(EffectAction.Opaque.class, ability.actions().get("x"));
    }

    @Test
    void customTypesCannotShadowBuiltIns() {
        assertThrows(IllegalArgumentException.class,
                () -> EffectTypeRegistry.builtIns().with(AnatomicaId.of("anatomica", "disable"), (s, f, j) -> null));
    }

    @Test
    void parsesPreventDeathAndOnDeathHookOnImplantsOnly() {
        EffectSet set = parser(false).parseImplantEffects("f.json", IMPLANT, json("""
                {"save":{"type":"anatomica:prevent_death","health":4.0,"cooldown":6000,"actions":{
                    "r":{"type":"anatomica:apply_mob_effect","effect":"minecraft:regeneration","duration":100}}},
                 "plain":{"type":"anatomica:prevent_death"},
                 "last":{"type":"anatomica:on_death","actions":{
                    "d":{"type":"anatomica:resource_change","resource":"ex:energy","amount":-5}}}}"""));

        EffectBlock.PreventDeath save = set.preventDeaths().get("save");
        assertEquals(4.0F, save.health());
        assertEquals(6000L, save.cooldownTicks());
        assertEquals(Set.of("r"), save.actions().keySet());
        assertEquals(new EffectBlock.PreventDeath(1.0F, 0L, java.util.Map.of()), set.preventDeaths().get("plain"));
        assertEquals(Set.of("last"), set.hooks(EffectBlock.HookKind.DEATH).keySet());

        DataValidationException tier = org.junit.jupiter.api.Assertions.assertThrows(DataValidationException.class,
                () -> parser(false).parseTierEffects("t.json", "overflow_tiers.x.effects",
                        json("{\"s\":{\"type\":\"anatomica:prevent_death\"}}")));
        assertTrue(tier.getMessage().contains("prevent_death"), tier.getMessage());
        DataValidationException health = org.junit.jupiter.api.Assertions.assertThrows(DataValidationException.class,
                () -> parser(false).parseImplantEffects("f.json", IMPLANT,
                        json("{\"s\":{\"type\":\"anatomica:prevent_death\",\"health\":0}}")));
        assertTrue(health.getMessage().contains("effects.s.health"), health.getMessage());
    }
}
