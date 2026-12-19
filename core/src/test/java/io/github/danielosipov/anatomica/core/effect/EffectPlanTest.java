package io.github.danielosipov.anatomica.core.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.TestDatapack;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPackLoader;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.runtime.InactiveMath;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EffectPlanTest {
    static final AnatomicaId CHIP = AnatomicaId.of("ex", "chip");
    static final AnatomicaId EYE = AnatomicaId.of("ex", "eye");
    static final UUID C1 = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    static final UUID C2 = UUID.fromString("00000000-0000-0000-0000-0000000000c2");
    static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");

    static AnatomicaDataPack pack() {
        Map<AnatomicaId, NamedJson> implants = new LinkedHashMap<>();
        implants.put(CHIP, TestFixtures.named("chip", """
                {"kind":"extension","resources":{"ex:capacity":{"cost":3}},
                 "effects":{"speed":{"type":"anatomica:attribute_modifier","attribute":"minecraft:generic.movement_speed",
                                     "amount":0.1,"operation":"add_multiplied_total"},
                            "nv":{"type":"anatomica:mob_effect","effect":"minecraft:night_vision"},
                            "zap":{"type":"anatomica:on_attack","actions":{}}}}"""));
        implants.put(EYE, TestFixtures.named("eye", """
                {"kind":"extension","effects":{"nv":{"type":"anatomica:mob_effect","effect":"minecraft:night_vision","amplifier":1}}}"""));
        List<String> errors = new ArrayList<>();
        AnatomicaDataPack pack = AnatomicaDataPackLoader.assemble(TestDatapack.withBundledBody()
                        .with("anatomica/body_patches", AnatomicaId.of("ex", "patch"),
                                "{\"parts\":{\"anatomica:torso\":{\"slots\":{\"a\":{},\"b\":{}}}}}")
                        .with("anatomica/implant", implants)
                        .with("anatomica/resource", AnatomicaId.of("ex", "capacity"), """
                                {"mode":"allocation","base_max":4,"overflow_tiers":{"strain":{"above":0,"effects":{
                                  "slow":{"type":"anatomica:attribute_modifier","attribute":"minecraft:generic.movement_speed",
                                          "amount":-0.2,"operation":"add_multiplied_total"},
                                  "glitch":{"type":"anatomica:on_tick","interval":20,"actions":{}}}}}}"""),
                AnatomicaDataPack.builtInDefault(), AnatomicaDataPackLoader.Platform.BUILT_IN, errors::add, errors::add).pack();
        assertEquals(List.of(), errors);
        return pack;
    }

    static ImplantInstanceRecord inst(UUID id, AnatomicaId implant, String slot) {
        return new ImplantInstanceRecord(id, implant, ImplantKind.EXTENSION,
                new SlotAddress.PartSlot(CoreIds.TORSO, slot).toString(), Optional.empty(), 0L, 0L, 0L, 0.0, Map.of());
    }

    static BodyState body(ImplantInstanceRecord... instances) {
        Map<UUID, ImplantInstanceRecord> map = new LinkedHashMap<>();
        for (ImplantInstanceRecord i : instances) {
            map.put(i.instanceId(), i);
        }
        return BodyState.empty().withImplants(map);
    }

    @Test
    void plansKeyedModifiersMergedMobEffectsTierEffectsAndHooks() {
        AnatomicaDataPack pack = pack();
        EffectPlan plan = EffectPlan.of(pack, OWNER, body(inst(C1, CHIP, "a"), inst(C2, CHIP, "b")));

        assertEquals(Set.of("effect/" + C1 + "/speed", "effect/" + C2 + "/speed", "resource/ex/capacity/strain/slow"),
                plan.attributeModifiers().keySet(), "6 used > 4 max -> strain tier");
        assertEquals(Map.of(AnatomicaId.parse("minecraft:night_vision"), 0), amplifiers(plan));
        assertEquals(2, plan.hooks(EffectBlock.HookKind.ATTACK).size());
        EffectPlan.HookSource tierHook = plan.hooks(EffectBlock.HookKind.TICK).get(0);
        assertEquals(Optional.empty(), tierHook.instanceId());
        assertEquals("glitch", tierHook.key());
    }

    @Test
    void disabledInstancesContributeNothingAndStrongestMobEffectWins() {
        AnatomicaDataPack pack = pack();
        BodyState state = InactiveMath.disable(body(inst(C1, CHIP, "a"), inst(C2, EYE, "b")), C1, 0L, 10L);
        EffectPlan plan = EffectPlan.of(pack, OWNER, state);
        assertTrue(plan.attributeModifiers().isEmpty());
        assertEquals(Map.of(AnatomicaId.parse("minecraft:night_vision"), 1), amplifiers(plan));
        assertTrue(plan.hooks(EffectBlock.HookKind.ATTACK).isEmpty());
        assertTrue(EffectPlan.of(pack, OWNER, BodyState.empty()).isEmpty());
    }

    private static Map<AnatomicaId, Integer> amplifiers(EffectPlan plan) {
        Map<AnatomicaId, Integer> out = new java.util.LinkedHashMap<>();
        plan.mobEffects().forEach((id, block) -> out.put(id, block.amplifier()));
        return out;
    }

    @Test
    void activeDeficitRulesContributeTheirGenericEffectsUnlessSuspended() {
        AnatomicaDataPack pack = AnatomicaDataPack.builtInDefault();
        BodyState oneHand = BodyState.empty().withPartState(pack.schema(),
                io.github.danielosipov.anatomica.core.CoreIds.LEFT_ARM,
                io.github.danielosipov.anatomica.core.body.CorePartState.MISSING);

        EffectPlan plan = EffectPlan.of(pack, OWNER, oneHand, false);
        assertEquals(Set.of("deficit/anatomica/left_hand_missing/mining"), plan.attributeModifiers().keySet());
        assertEquals(-0.5, plan.attributeModifiers().get("deficit/anatomica/left_hand_missing/mining").amount(), 1e-9);
        assertTrue(EffectPlan.of(pack, OWNER, oneHand, true).isEmpty(), "Creative/Spectator suspends deficits");
        assertEquals(plan.attributeModifiers(), EffectPlan.of(pack, OWNER, oneHand).attributeModifiers());
    }
}
