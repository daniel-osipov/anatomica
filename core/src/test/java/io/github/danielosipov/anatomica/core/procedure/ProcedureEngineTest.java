package io.github.danielosipov.anatomica.core.procedure;

import static io.github.danielosipov.anatomica.core.TestFixtures.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload.Implant;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload.NaturalPart;
import io.github.danielosipov.anatomica.core.procedure.ProcedureMessage.Severity;
import io.github.danielosipov.anatomica.core.procedure.ProcedureStep.AddExtension;
import io.github.danielosipov.anatomica.core.procedure.ProcedureStep.AddMarker;
import io.github.danielosipov.anatomica.core.procedure.ProcedureStep.Install;
import io.github.danielosipov.anatomica.core.procedure.ProcedureStep.Remove;
import io.github.danielosipov.anatomica.core.procedure.ProcedureStep.RemoveExtension;
import io.github.danielosipov.anatomica.core.procedure.ProcedureStep.RemoveMarker;
import io.github.danielosipov.anatomica.core.procedure.ProcedureStep.Replace;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProcedureEngineTest {
    private static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final BodyClock CLOCK = new BodyClock() {
        @Override public long worldTime() { return 500L; }
        @Override public long playTime() { return 70L; }
    };
    private static final ProcedureEngine ENGINE = new ProcedureEngine(pack());
    private static final SlotAddress TORSO_A = new SlotAddress.PartSlot(CoreIds.TORSO, "a");
    private static final SlotAddress TORSO_B = new SlotAddress.PartSlot(CoreIds.TORSO, "b");

    private static Implant implant(AnatomicaId id) {
        return new Implant(id, Optional.empty());
    }

    private static UUID uuid(int n) {
        return new UUID(0xABCDL, n);
    }

    private static ProcedureResult run(BodyState state, ProcedureStep... steps) {
        return ENGINE.validate(state, OWNER, new ProcedurePlan(List.of(steps)), false, CLOCK);
    }

    private static BodyState commit(BodyState state, ProcedureStep... steps) {
        ProcedureResult r = ENGINE.commit(state, OWNER, new ProcedurePlan(List.of(steps)), false, CLOCK);
        assertTrue(r.ok(), r.messages().toString());
        return r.state();
    }

    private static List<String> codes(ProcedureResult r, Severity sev) {
        return r.messages().stream().filter(m -> m.severity() == sev).map(ProcedureMessage::code).toList();
    }

    @Test
    void replaceNaturalArmEmitsPartAndLaterStepsSeeProvidedSlots() {
        UUID arm = uuid(1);
        UUID blade = uuid(2);
        ProcedureResult r = run(BodyState.empty(),
                new Replace(implant(CYBER_ARM), CoreIds.RIGHT_ARM, arm),
                new AddExtension(implant(ARM_BLADE), new SlotAddress.ImplantSlot(arm, "forearm"), blade));

        assertEquals(List.of(), codes(r, Severity.ERROR));
        assertEquals(List.of(new NaturalPart(CoreIds.RIGHT_ARM, OriginRecord.SELF)), r.emitted());
        assertEquals(CorePartState.REPLACED, r.state().parts().get(CoreIds.RIGHT_ARM).state());
        assertEquals(Optional.of(arm), r.state().parts().get(CoreIds.RIGHT_ARM).replacementInstanceId());
        ImplantInstanceRecord installed = r.state().implants().get(blade);
        assertEquals(arm + "#forearm", installed.slotAddress());
        assertEquals(ImplantKind.EXTENSION, installed.kind());
        assertEquals(500L, installed.installedWorldTime());
        assertEquals(70L, installed.installedPlayTime());
    }

    @Test
    void installNaturalPartOrReplacementOntoMissingPartOnly() {
        BodyState noArm = BodyState.empty().withPartState(pack().schema(), CoreIds.LEFT_ARM, CorePartState.MISSING);
        OriginRecord foreign = new OriginRecord.Player(UUID.randomUUID(), Optional.of("Bob"));

        BodyState transplanted = commit(noArm, new Install(new NaturalPart(CoreIds.LEFT_ARM, foreign), CoreIds.LEFT_ARM, uuid(1)));
        assertEquals(CorePartState.NATURAL, transplanted.parts().get(CoreIds.LEFT_ARM).state());
        assertEquals(foreign, transplanted.parts().get(CoreIds.LEFT_ARM).origin());
        assertEquals(500L, transplanted.lastProcedureWorldTime());
        assertEquals(70L, transplanted.lastProcedurePlayTime());

        assertEquals(List.of("part_not_missing"), codes(run(BodyState.empty(),
                new Install(implant(CYBER_ARM), CoreIds.LEFT_ARM, uuid(1))), Severity.ERROR));
        assertEquals(List.of("wrong_target"), codes(run(noArm,
                new Install(new NaturalPart(CoreIds.RIGHT_ARM, OriginRecord.SELF), CoreIds.LEFT_ARM, uuid(1))), Severity.ERROR));
    }

    @Test
    void reportsStructuralErrorsPerStep() {
        assertEquals(List.of("category_mismatch"), codes(run(BodyState.empty(),
                new AddExtension(implant(ARM_BLADE), TORSO_A, uuid(1))), Severity.ERROR));
        assertEquals(List.of("slot_unavailable"), codes(run(BodyState.empty(),
                new AddExtension(implant(BATTERY), new SlotAddress.PartSlot(CoreIds.TORSO, "zzz"), uuid(1))), Severity.ERROR));
        assertEquals(List.of("slot_occupied"), codes(run(BodyState.empty(),
                new AddExtension(implant(BATTERY), TORSO_A, uuid(1)),
                new AddExtension(implant(BATTERY), TORSO_A, uuid(2))), Severity.ERROR));
        assertEquals(List.of("unknown_implant"), codes(run(BodyState.empty(),
                new AddExtension(implant(AnatomicaId.of("ex", "nope")), TORSO_A, uuid(1))), Severity.ERROR));
        assertEquals(List.of("not_an_extension"), codes(run(BodyState.empty(),
                new AddExtension(implant(CYBER_ARM), TORSO_A, uuid(1))), Severity.ERROR));
        assertEquals(List.of("wrong_target"), codes(run(BodyState.empty(),
                new Replace(implant(CYBER_ARM), CoreIds.LEFT_EYE, uuid(1))), Severity.ERROR));
        assertEquals(List.of("part_not_replaceable"), codes(run(BodyState.empty(),
                new Replace(implant(CYBER_ARM), CoreIds.BRAIN, uuid(1))), Severity.ERROR));
        assertEquals(List.of("part_not_removable"), codes(run(BodyState.empty(),
                new Remove(CoreIds.SKELETON)), Severity.ERROR));
        assertEquals(List.of("body_locked"), codes(ENGINE.validate(BodyState.empty(), OWNER,
                new ProcedurePlan(List.of(new Remove(CoreIds.LEFT_ARM))), true, CLOCK), Severity.ERROR));

        ProcedureResult second = run(BodyState.empty(),
                new AddExtension(implant(SECONDARY_HEART), TORSO_A, uuid(1)),
                new AddExtension(implant(SECONDARY_HEART), TORSO_B, uuid(2)));
        assertEquals(List.of("condition_failed"), codes(second, Severity.ERROR));
        ProcedureMessage msg = second.messages().getFirst();
        assertEquals(1, msg.stepIndex());
        assertEquals(List.of(SECONDARY_HEART.toString(), "anatomica:not"), msg.args());
    }

    @Test
    void duplicatesInDistinctSlotsGetDistinctInstances() {
        BodyState s = commit(BodyState.empty(),
                new AddExtension(implant(BATTERY), TORSO_A, uuid(1)),
                new AddExtension(implant(BATTERY), TORSO_B, uuid(2)));
        assertEquals(2, s.implants().size());
        assertEquals(List.of("instance_id_collision"), codes(run(s,
                new AddExtension(implant(BATTERY), new SlotAddress.PartSlot(CoreIds.RIGHT_ARM, "skin"), uuid(1))), Severity.ERROR));
    }

    @Test
    void removingHostCascadesExtensionsAndWarnsAboutLostFunctions() {
        UUID arm = uuid(1);
        UUID blade = uuid(2);
        BodyState armed = commit(BodyState.empty(),
                new Replace(implant(CYBER_ARM), CoreIds.RIGHT_ARM, arm),
                new AddExtension(implant(ARM_BLADE), new SlotAddress.ImplantSlot(arm, "wrist"), blade));

        ProcedureResult r = run(armed, new Remove(CoreIds.RIGHT_ARM));
        assertEquals(List.of(), codes(r, Severity.ERROR));
        assertEquals(List.of("cascade_removal", "function_lost"), codes(r, Severity.WARNING));
        assertEquals(List.of(implant(CYBER_ARM), implant(ARM_BLADE)), r.emitted());
        assertTrue(r.state().implants().isEmpty());
        assertEquals(CorePartState.MISSING, r.state().parts().get(CoreIds.RIGHT_ARM).state());

        ProcedureResult byExt = run(armed, new RemoveExtension(new InstanceRef.ById(blade)));
        assertEquals(List.of(implant(ARM_BLADE)), byExt.emitted());
        ProcedureResult bySlot = run(armed, new RemoveExtension(new InstanceRef.BySlot(new SlotAddress.ImplantSlot(arm, "wrist"))));
        assertEquals(byExt.state(), bySlot.state());
        assertEquals(List.of("unknown_instance"), codes(run(armed, new RemoveExtension(new InstanceRef.ById(uuid(9)))), Severity.ERROR));
    }

    @Test
    void brokenConditionsCascadeExtensions() {
        BodyState withOcculobe = commit(BodyState.empty(), new AddExtension(implant(OCCULOBE), TORSO_A, uuid(1)));
        ProcedureResult r = run(withOcculobe, new Remove(CoreIds.LEFT_EYE));
        assertEquals(List.of("cascade_removal", "function_lost"), codes(r, Severity.WARNING));
        ProcedureMessage cascade = r.messages().getFirst();
        assertEquals(List.of(uuid(1).toString(), OCCULOBE.toString(), "condition_failed"), cascade.args());
        assertEquals(List.of(new NaturalPart(CoreIds.LEFT_EYE, OriginRecord.SELF), implant(OCCULOBE)), r.emitted());
    }

    @Test
    void markersAddAndRemoveOnBodyAndParts() {
        AnatomicaId path = AnatomicaId.of("ex", "astartes_path");
        BodyState marked = commit(BodyState.empty(),
                new AddMarker(path, Optional.empty(), "v1"),
                new AddMarker(CoreIds.PERMANENT_MARKER, Optional.of(CoreIds.LEFT_EYE), ""));
        assertEquals("v1", marked.markers().get(path));
        assertTrue(marked.parts().get(CoreIds.LEFT_EYE).markers().containsKey(CoreIds.PERMANENT_MARKER));

        BodyState cleared = commit(marked,
                new RemoveMarker(path, Optional.empty()),
                new RemoveMarker(CoreIds.PERMANENT_MARKER, Optional.of(CoreIds.LEFT_EYE)));
        assertTrue(cleared.markers().isEmpty());
        assertFalse(cleared.parts().containsKey(CoreIds.LEFT_EYE), "Part record compacts back to default");
        assertEquals(List.of("marker_absent"), codes(run(cleared, new RemoveMarker(path, Optional.empty())), Severity.ERROR));
    }

    @Test
    void permanentIsAnErrorOnVitalPartsWhateverTheirState() {
        BodyState noHeart = commit(BodyState.empty(), new Remove(CoreIds.HEART));
        BodyState cyberHeart = commit(BodyState.empty(), new Replace(implant(CYBER_HEART), CoreIds.HEART, uuid(1)));
        for (BodyState state : List.of(BodyState.empty(), noHeart, cyberHeart)) {
            ProcedureResult r = run(state, new AddMarker(CoreIds.PERMANENT_MARKER, Optional.of(CoreIds.HEART), ""));
            assertEquals(List.of("permanent_on_vital"), codes(r, Severity.ERROR), "Spec 4.5: " + state.parts());
            assertEquals(List.of(CoreIds.HEART.toString()), r.messages().getFirst().args());
        }
        assertEquals(List.of("permanent_on_vital"), codes(run(BodyState.empty(),
                new AddMarker(CoreIds.PERMANENT_MARKER, Optional.of(CoreIds.LUNGS), "")), Severity.ERROR));
        assertEquals(List.of(), codes(run(BodyState.empty(),
                new AddMarker(CoreIds.PERMANENT_MARKER, Optional.of(CoreIds.LEFT_EYE), "")), Severity.ERROR));
        assertEquals(List.of(), codes(run(BodyState.empty(),
                new AddMarker(AnatomicaId.of("ex", "other"), Optional.of(CoreIds.HEART), "")), Severity.ERROR),
                "only permanent is banned");
    }

    @Test
    void activatingAVitalRuleIsAFatalWarning() {
        ProcedureResult r = run(BodyState.empty(), new Remove(CoreIds.HEART));
        assertEquals(List.of(), codes(r, Severity.ERROR));
        assertEquals(List.of("function_lost", "fatal"), codes(r, Severity.WARNING), "Spec 7.3");
        assertEquals(List.of("anatomica:no_circulation"), r.messages().get(1).args());

        BodyState backup = commit(BodyState.empty(), new AddExtension(implant(SECONDARY_HEART), TORSO_A, uuid(1)));
        assertEquals(List.of(), codes(run(backup, new Remove(CoreIds.HEART)), Severity.WARNING),
                "another circulation source keeps the rule inactive");

        BodyState noLungs = commit(BodyState.empty(), new Remove(CoreIds.LUNGS));
        assertEquals(List.of(), codes(run(noLungs, new Remove(CoreIds.LEFT_ARM)), Severity.WARNING).stream()
                .filter("fatal"::equals).toList(), "an already active vital rule is not reported again");
    }

    @Test
    void commitWithErrorsChangesNothing() {
        BodyState before = BodyState.empty();
        ProcedureResult r = ENGINE.commit(before, OWNER,
                new ProcedurePlan(List.of(new Remove(CoreIds.LEFT_ARM), new Remove(CoreIds.SKELETON))), false, CLOCK);
        assertFalse(r.ok());
        assertSame(before, r.state());
        assertEquals(List.of(), r.emitted());
    }

    @Test
    void unknownImplantsBlockTheirSlotButAreNeverCascaded() {
        UUID ghost = uuid(7);
        BodyState s = new BodyState(BodyState.FORMAT_VERSION, java.util.Map.of(), java.util.Map.of(),
                java.util.Map.of(ghost, new ImplantInstanceRecord(ghost, AnatomicaId.of("gone", "x"), ImplantKind.EXTENSION,
                        TORSO_A.toString(), Optional.empty(), 0L, 0L, 0L, 0.0, java.util.Map.of())),
                0L, 0L, java.util.Map.of(), java.util.Map.of());
        assertEquals(List.of("slot_occupied"), codes(run(s, new AddExtension(implant(BATTERY), TORSO_A, uuid(1))), Severity.ERROR));
        ProcedureResult other = run(s, new Remove(CoreIds.LEFT_ARM));
        assertTrue(other.state().implants().containsKey(ghost));
    }

    @Test
    void committedBodiesRoundTripThroughStorageV1WithoutFormatChanges() {
        UUID arm = uuid(1);
        BodyState s = commit(BodyState.empty(),
                new Replace(new Implant(CYBER_ARM, Optional.of(new OriginRecord.Mob(AnatomicaId.of("minecraft", "zombie")))),
                        CoreIds.RIGHT_ARM, arm),
                new AddExtension(implant(ARM_BLADE), new SlotAddress.ImplantSlot(arm, "forearm"), uuid(2)),
                new AddMarker(AnatomicaId.of("ex", "path"), Optional.empty(), "x"));
        BodyState reloaded = io.github.danielosipov.anatomica.core.data.BodyJsonCodec.fromJson(
                io.github.danielosipov.anatomica.core.data.BodyJsonCodec.toJson(s));
        assertEquals(s, reloaded);
    }
}
