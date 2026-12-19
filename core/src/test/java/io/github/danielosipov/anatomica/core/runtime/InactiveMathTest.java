package io.github.danielosipov.anatomica.core.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.M3Fixtures;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.effect.EffectAction;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntUnaryOperator;
import org.junit.jupiter.api.Test;

class InactiveMathTest {
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final AnatomicaId EMP = AnatomicaId.of("ex", "emp");

    static BodyState body() {
        Map<UUID, ImplantInstanceRecord> implants = new LinkedHashMap<>();
        implants.put(A, instance(A));
        implants.put(B, instance(B));
        return BodyState.empty().withImplants(implants);
    }

    static ImplantInstanceRecord instance(UUID id) {
        return new ImplantInstanceRecord(id, AnatomicaId.of("ex", "chip"), ImplantKind.EXTENSION,
                torso("a"), Optional.empty(), 0L, 0L, 0L, 0.0, Map.of());
    }

    @Test
    void disableExtendsButNeverShortens() {
        BodyState s = InactiveMath.disable(body(), A, 100L, 50L);
        assertEquals(150L, s.implants().get(A).disabledUntilWorldTime());
        assertTrue(s.implants().get(A).disabled());
        assertFalse(s.implants().get(B).disabled());
        assertEquals(150L, InactiveMath.disable(s, A, 110L, 10L).implants().get(A).disabledUntilWorldTime());
        assertEquals(300L, InactiveMath.disable(s, A, 110L, 190L).implants().get(A).disabledUntilWorldTime());
        assertThrows(IllegalArgumentException.class, () -> InactiveMath.disable(body(), A, 0L, 0L));
        assertThrows(IllegalArgumentException.class, () -> InactiveMath.disable(body(), UUID.randomUUID(), 0L, 5L));
    }

    @Test
    void expiredListsOnlyElapsedDisablesAndClearResets() {
        BodyState s = InactiveMath.disable(InactiveMath.disable(body(), A, 0L, 10L), B, 0L, 100L);
        assertEquals(List.of(), InactiveMath.expired(s, 9L));
        assertEquals(List.of(new InactiveMath.Expiry(A, CoreIds.DISABLED_REASON, 10L)), InactiveMath.expired(s, 10L));
        assertEquals(List.of(A, B), InactiveMath.expired(s, 1000L).stream().map(InactiveMath.Expiry::instanceId).toList());
        BodyState cleared = InactiveMath.clear(s, InactiveMath.expired(s, 10L));
        assertFalse(cleared.implants().get(A).disabled());
        assertTrue(cleared.implants().get(B).disabled());
    }

    @Test
    void modReasonsAreTimedOrOpenAndNeverShortened() {
        BodyState s = InactiveMath.addReason(body(), A, EMP, 100L, java.util.OptionalLong.of(50L));
        ImplantInstanceRecord a = s.implants().get(A);
        assertTrue(a.inactive());
        assertFalse(a.disabled(), "a mod reason is not the disabled reason");
        assertEquals(Map.of(EMP, 150L), a.inactiveReasons());
        assertEquals(150L, InactiveMath.addReason(s, A, EMP, 110L, java.util.OptionalLong.of(10L))
                .implants().get(A).inactiveReasons().get(EMP));
        BodyState open = InactiveMath.addReason(s, A, EMP, 110L, java.util.OptionalLong.empty());
        assertEquals(0L, open.implants().get(A).inactiveReasons().get(EMP), "an open reason outlasts any duration");
        assertEquals(0L, InactiveMath.addReason(open, A, EMP, 110L, java.util.OptionalLong.of(5L))
                .implants().get(A).inactiveReasons().get(EMP));
        assertEquals(List.of(), InactiveMath.expired(open, Long.MAX_VALUE), "open reasons never expire");
        assertThrows(IllegalArgumentException.class,
                () -> InactiveMath.addReason(body(), A, EMP, 0L, java.util.OptionalLong.of(0L)));
    }

    @Test
    void removeReasonLeavesOtherReasons() {
        BodyState s = InactiveMath.disable(InactiveMath.addReason(body(), A, EMP, 0L, java.util.OptionalLong.empty()),
                A, 0L, 20L);
        BodyState removed = InactiveMath.removeReason(s, A, EMP);
        assertFalse(removed.implants().get(A).inactiveReasons().containsKey(EMP));
        assertTrue(removed.implants().get(A).inactive(), "still disabled");
        assertTrue(InactiveMath.removeReason(removed, A, EMP) == removed, "removing an absent reason changes nothing");
    }

    @Test
    void clearOnDeathDropsReasonsButKeepsToggles() {
        AnatomicaId toggle = AnatomicaId.of("ex", "night_vision");
        BodyState s = InactiveMath.disable(InactiveMath.addReason(body(), A, EMP, 0L, java.util.OptionalLong.empty()),
                B, 0L, 20L);
        s = s.withImplant(s.implants().get(A).withToggles(Map.of(toggle, false)));
        BodyState cleared = InactiveMath.clearAll(s);
        assertFalse(cleared.implants().get(A).inactive());
        assertFalse(cleared.implants().get(B).inactive());
        assertEquals(Map.of(toggle, false), cleared.implants().get(A).toggles());
    }

    @Test
    void targetsResolveSelfImplantAndTagAmongAttachedInstances() {
        AnatomicaDataPack pack = M3Fixtures.pack();
        UUID battery = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
        UUID gland = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
        UUID detached = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
        Map<UUID, ImplantInstanceRecord> implants = new LinkedHashMap<>();
        implants.put(battery, placed(battery, M3Fixtures.BATTERY, torso("a")));
        implants.put(gland, placed(gland, M3Fixtures.GLAND, torso("b")));
        implants.put(detached, placed(detached, M3Fixtures.GLAND, torso("missing")));
        BodyState state = BodyState.empty().withImplants(implants);
        EvaluatedBody evaluated = BodyEvaluator.evaluate(state, pack, UUID.randomUUID());
        IntUnaryOperator first = bound -> 0;
        IntUnaryOperator last = bound -> bound - 1;

        var self = new EffectAction.Disable(EffectAction.DisableTarget.SELF, Optional.empty(), false, 20L);
        assertEquals(List.of(battery), InactiveMath.targets(pack, evaluated, state, Optional.of(battery), self, first));
        assertEquals(List.of(), InactiveMath.targets(pack, evaluated, state, Optional.empty(), self, first));

        var byImplant = new EffectAction.Disable(EffectAction.DisableTarget.IMPLANT, Optional.of(M3Fixtures.GLAND),
                false, 20L);
        assertEquals(List.of(gland), InactiveMath.targets(pack, evaluated, state, Optional.empty(), byImplant, first));

        var byTag = new EffectAction.Disable(EffectAction.DisableTarget.TAG, Optional.of(AnatomicaId.of("ex", "organic")),
                false, 20L);
        assertEquals(List.of(gland), InactiveMath.targets(pack, evaluated, state, Optional.empty(), byTag, first));

        var anyMount = new EffectAction.Disable(EffectAction.DisableTarget.IMPLANT, Optional.of(M3Fixtures.BATTERY),
                true, 20L);
        assertEquals(List.of(battery), InactiveMath.targets(pack, evaluated, state, Optional.empty(), anyMount, last));
    }

    @Test
    void randomTargetPrefersInstancesThatAreNotYetDisabled() {
        AnatomicaDataPack pack = M3Fixtures.pack();
        UUID a = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
        UUID b = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
        Map<UUID, ImplantInstanceRecord> implants = new LinkedHashMap<>();
        implants.put(a, placed(a, M3Fixtures.GLAND, torso("a")));
        implants.put(b, placed(b, M3Fixtures.GLAND, torso("b")));
        BodyState state = InactiveMath.disable(BodyState.empty().withImplants(implants), a, 0L, 100L);
        EvaluatedBody evaluated = BodyEvaluator.evaluate(state, pack, UUID.randomUUID());
        var random = new EffectAction.Disable(EffectAction.DisableTarget.TAG, Optional.of(AnatomicaId.of("ex", "organic")),
                true, 20L);

        assertEquals(List.of(b), InactiveMath.targets(pack, evaluated, state, Optional.empty(), random, bound -> 0));
        BodyState both = InactiveMath.disable(state, b, 0L, 100L);
        assertEquals(List.of(), InactiveMath.targets(pack, BodyEvaluator.evaluate(both, pack, UUID.randomUUID()),
                both, Optional.empty(), random, bound -> 0));
    }

    static String torso(String slot) {
        return new SlotAddress.PartSlot(CoreIds.TORSO, slot).toString();
    }

    static ImplantInstanceRecord placed(UUID id, AnatomicaId implant, String slot) {
        return new ImplantInstanceRecord(id, implant, ImplantKind.EXTENSION, slot, Optional.empty(), 0L, 0L, 0L, 0.0,
                Map.of());
    }
}
