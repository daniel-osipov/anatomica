package io.github.danielosipov.anatomica.core.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BodyStateAndEvaluatorTest {

    private static final BodySchema SCHEMA = AnatomicaDataPack.builtInDefault().schema();
    private static final UUID OWNER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Test
    void emptyBodyEvaluatesTo16NaturalPartsAnd11Functions() {
        EvaluatedBody evaluated = BodyEvaluator.evaluate(BodyState.empty(), SCHEMA, OWNER_ID, Set.of());

        assertEquals(18, SCHEMA.parts().size());
        assertEquals(12, evaluated.functions().size());
        assertTrue(evaluated.isUnmodified(Set.of()));
        assertFalse(evaluated.appearance().legless());
        assertEquals(CorePartState.NATURAL, evaluated.part(CoreIds.LEFT_ARM).orElseThrow().state());
    }

    @Test
    void missingPartsUpdateFunctionsCompactsOnRestoreAndDetectsLegless() {
        BodyState noLeftArm = BodyState.empty().withPartState(SCHEMA, CoreIds.LEFT_ARM, CorePartState.MISSING);
        EvaluatedBody evalArm = BodyEvaluator.evaluate(noLeftArm, SCHEMA, OWNER_ID, Set.of());

        assertFalse(evalArm.functions().contains(CoreIds.LEFT_HAND));
        assertTrue(evalArm.functions().contains(CoreIds.RIGHT_HAND));
        assertEquals(11, evalArm.functions().size());
        assertFalse(evalArm.isUnmodified(Set.of()));
        assertFalse(evalArm.appearance().legless());

        BodyState restored = noLeftArm.withPartState(SCHEMA, CoreIds.LEFT_ARM, CorePartState.NATURAL);
        assertTrue(restored.parts().isEmpty());
        assertTrue(BodyEvaluator.evaluate(restored, SCHEMA, OWNER_ID, Set.of()).isUnmodified(Set.of()));

        BodyState oneLeg = restored.withPartState(SCHEMA, CoreIds.LEFT_LEG, CorePartState.MISSING);
        assertFalse(BodyEvaluator.evaluate(oneLeg, SCHEMA, OWNER_ID, Set.of()).appearance().legless());

        BodyState twoLegs = oneLeg.withPartState(SCHEMA, CoreIds.RIGHT_LEG, CorePartState.MISSING);
        EvaluatedBody evalLegless = BodyEvaluator.evaluate(twoLegs, SCHEMA, OWNER_ID, Set.of());
        assertTrue(evalLegless.appearance().legless());
        assertFalse(evalLegless.functions().contains(CoreIds.LEFT_LOCOMOTION));
        assertFalse(evalLegless.functions().contains(CoreIds.RIGHT_LOCOMOTION));
    }

    @Test
    void rejectsRemovingNonRemovableOrUnknownParts() {
        assertThrows(IllegalArgumentException.class,
                () -> BodyState.empty().withPartState(SCHEMA, CoreIds.BRAIN, CorePartState.MISSING));
        assertThrows(IllegalArgumentException.class,
                () -> BodyState.empty().withPartState(SCHEMA, CoreIds.HEAD, CorePartState.MISSING));
        assertThrows(IllegalArgumentException.class,
                () -> BodyState.empty().withPartState(SCHEMA, AnatomicaId.parse("anatomica:nonexistent"), CorePartState.MISSING));
    }

    @Test
    void unknownReplacementImplantEvaluatesAsNaturalWithoutMutatingStorage() {
        UUID instanceId = UUID.randomUUID();
        AnatomicaId missingModImplant = AnatomicaId.parse("removedmod:bionic_arm");

        ImplantInstanceRecord instance = new ImplantInstanceRecord(
                instanceId,
                missingModImplant,
                ImplantKind.REPLACEMENT,
                "part:anatomica:left_arm",
                Optional.empty(),
                100L,
                50L,
                0L,
                0.0,
                Map.of()
        );
        PartRecord replacedPart = new PartRecord(
                CorePartState.REPLACED,
                OriginRecord.SELF,
                Optional.of(instanceId),
                Map.of()
        );
        BodyState state = new BodyState(
                BodyState.FORMAT_VERSION,
                Map.of(CoreIds.LEFT_ARM, replacedPart),
                Map.of(),
                Map.of(instanceId, instance),
                100L,
                50L,
                Map.of(),
                Map.of()
        );

        // With unknown implant: evaluated as NATURAL, provides LEFT_HAND, storage preserved
        EvaluatedBody fallbackEval = BodyEvaluator.evaluate(state, SCHEMA, OWNER_ID, Set.of());
        EvaluatedPart evalLeftArm = fallbackEval.part(CoreIds.LEFT_ARM).orElseThrow();
        assertEquals(CorePartState.NATURAL, evalLeftArm.state());
        assertTrue(evalLeftArm.replacementId().isEmpty());
        assertTrue(fallbackEval.functions().contains(CoreIds.LEFT_HAND));
        assertTrue(state.implants().containsKey(instanceId));

        // When the mod returns: knownImplantIds contains the implant, evaluated as REPLACED
        EvaluatedBody activeEval = BodyEvaluator.evaluate(state, SCHEMA, OWNER_ID, Set.of(missingModImplant));
        assertEquals(CorePartState.REPLACED, activeEval.part(CoreIds.LEFT_ARM).orElseThrow().state());
        assertEquals(Optional.of(missingModImplant), activeEval.part(CoreIds.LEFT_ARM).orElseThrow().replacementId());
    }

    @Test
    void isUnmodifiedRespectsIgnoredMarkersAndDeathResetPreservesPermanentMissingParts() {
        AnatomicaId ignoredMarker = AnatomicaId.parse("spacemarine:scanned");
        AnatomicaId pathMarker = AnatomicaId.parse("spacemarine:astartes_path");
        UUID instId = UUID.randomUUID();

        BodyState state = new BodyState(
                BodyState.FORMAT_VERSION,
                Map.of(
                        CoreIds.LEFT_EYE, new PartRecord(
                                CorePartState.MISSING,
                                OriginRecord.SELF,
                                Optional.empty(),
                                Map.of(CoreIds.PERMANENT_MARKER, "")
                        ),
                        CoreIds.RIGHT_ARM, new PartRecord(
                                CorePartState.MISSING,
                                OriginRecord.SELF,
                                Optional.empty(),
                                Map.of()
                        )
                ),
                Map.of(pathMarker, "1", ignoredMarker, "ok"),
                Map.of(instId, new ImplantInstanceRecord(
                        instId, AnatomicaId.parse("cyber:battery"), ImplantKind.EXTENSION,
                        "part:anatomica:torso/slot:0", Optional.empty(), 10L, 10L, 999L, 5.0, Map.of())),
                10L,
                10L,
                Map.of(AnatomicaId.parse("cyber:energy"), new PoolResourceRecord(12.5, 10L)),
                Map.of(AnatomicaId.parse("anatomica:no_circulation"), 120)
        );

        // keepInventory = true: keeps everything, clears disabledUntilWorldTime
        AnatomicaDataPack pack = AnatomicaDataPack.builtInDefault();
        BodyState keep = io.github.danielosipov.anatomica.core.death.DeathRouter.route(state, pack, Map.of(), true, false,
                false, OWNER_ID, BodyClock.fixed(0L, 0L)).respawnBody();
        assertEquals(0L, keep.implants().get(instId).disabledUntilWorldTime());
        assertEquals(CorePartState.MISSING, keep.parts().get(CoreIds.RIGHT_ARM).state());

        // keepInventory = false: clears resources/graceTimers/non-permanent missing, keeps permanent & markers;
        // implants of unknown definitions stay (their mod may return, Spec 15.1)
        BodyState reset = io.github.danielosipov.anatomica.core.death.DeathRouter.route(state, pack, Map.of(), false,
                false, false, OWNER_ID, BodyClock.fixed(0L, 0L)).respawnBody();
        assertEquals(Set.of(instId), reset.implants().keySet());
        assertTrue(reset.resources().isEmpty());
        assertTrue(reset.graceTimers().isEmpty());
        assertEquals(Map.of(pathMarker, "1", ignoredMarker, "ok"), reset.markers());
        assertEquals(CorePartState.MISSING, reset.parts().get(CoreIds.LEFT_EYE).state());
        assertFalse(reset.parts().containsKey(CoreIds.RIGHT_ARM));

        // Ignored marker check on clean body with marker
        BodyState onlyMarked = new BodyState(
                BodyState.FORMAT_VERSION, Map.of(), Map.of(ignoredMarker, ""), Map.of(),
                0L, 0L, Map.of(), Map.of()
        );
        assertFalse(BodyEvaluator.evaluate(onlyMarked, SCHEMA, OWNER_ID, Set.of()).isUnmodified(Set.of()));
        assertTrue(BodyEvaluator.evaluate(onlyMarked, SCHEMA, OWNER_ID, Set.of()).isUnmodified(Set.of(ignoredMarker)));
    }

    @Test
    void withGraceTimersReplacesOnlyTheTimers() {
        BodyState state = BodyState.empty().withPartState(SCHEMA, CoreIds.HEART, CorePartState.MISSING);
        Map<AnatomicaId, Integer> timers = Map.of(CoreIds.id("no_circulation"), 120);
        BodyState timed = state.withGraceTimers(timers);
        assertEquals(timers, timed.graceTimers());
        assertEquals(state.parts(), timed.parts());
        assertEquals(state, timed.withGraceTimers(Map.of()));
    }
}
