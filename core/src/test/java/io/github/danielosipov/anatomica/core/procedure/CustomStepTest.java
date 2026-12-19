package io.github.danielosipov.anatomica.core.procedure;

import static io.github.danielosipov.anatomica.core.TestFixtures.SECONDARY_HEART;
import static io.github.danielosipov.anatomica.core.TestFixtures.pack;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.procedure.ProcedureMessage.Severity;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CustomStepTest {
    private static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final BodyClock CLOCK = new BodyClock() {
        @Override public long worldTime() { return 1L; }
        @Override public long playTime() { return 1L; }
    };
    private static final AnatomicaId SWAP_HEART = AnatomicaId.of("ex", "swap_heart");
    private static final AnatomicaId NESTED = AnatomicaId.of("ex", "nested");
    private static final AnatomicaId REJECTING = AnatomicaId.of("ex", "rejecting");
    private static final UUID HEART_ID = new UUID(7L, 7L);
    private static final ItemPayload.Implant HEART = new ItemPayload.Implant(SECONDARY_HEART, Optional.empty());

    /** Removes the natural heart and installs the declared secondary heart into the slot named in params. */
    private static final CustomStepExpander SWAP = (params, body, state, inputs) -> CustomStepExpander.Expansion.of(List.of(
            new ProcedureStep.Remove(CoreIds.HEART),
            new ProcedureStep.AddExtension(HEART,
                    new SlotAddress.PartSlot(CoreIds.TORSO, params.get("slot").getAsString()), HEART_ID)));

    private static final ProcedureEngine ENGINE = new ProcedureEngine(pack(), Map.of(
            SWAP_HEART, SWAP,
            NESTED, (params, body, state, inputs) -> CustomStepExpander.Expansion.of(
                    List.of(new ProcedureStep.Custom(SWAP_HEART, params, inputs))),
            REJECTING, (params, body, state, inputs) -> CustomStepExpander.Expansion.rejected("no_heart_donor", List.of("x"))));

    private static ProcedureResult run(ProcedureStep... steps) {
        return ENGINE.validate(BodyState.empty(), OWNER, new ProcedurePlan(List.of(steps)), false, CLOCK);
    }

    private static JsonObject slot(String id) {
        JsonObject o = new JsonObject();
        o.addProperty("slot", id);
        return o;
    }

    private static List<String> errors(ProcedureResult r) {
        return r.messages().stream().filter(m -> m.severity() == Severity.ERROR).map(ProcedureMessage::code).toList();
    }

    @Test
    void expandsIntoBuiltInStepsAgainstTheSimulatedBody() {
        ProcedureResult r = run(new ProcedureStep.Custom(SWAP_HEART, slot("a"), List.of(HEART)));

        assertEquals(List.of(), errors(r));
        assertEquals(CorePartState.MISSING, r.state().parts().get(CoreIds.HEART).state());
        assertTrue(r.state().implants().containsKey(HEART_ID));
        assertTrue(r.emitted().contains(new ItemPayload.NaturalPart(CoreIds.HEART,
                io.github.danielosipov.anatomica.core.body.OriginRecord.SELF)));
    }

    @Test
    void reportsUnknownTypesRejectionsNestingAndUndeclaredItemsAtTheStepIndex() {
        ProcedureResult unknown = run(new ProcedureStep.AddMarker(AnatomicaId.of("ex", "m"), Optional.empty(), ""),
                new ProcedureStep.Custom(AnatomicaId.of("ex", "ghost"), new JsonObject(), List.of()));
        assertEquals(List.of("unknown_step_type"), errors(unknown));
        assertEquals(1, unknown.messages().getFirst().stepIndex());

        ProcedureResult rejected = run(new ProcedureStep.Custom(REJECTING, new JsonObject(), List.of()));
        assertEquals(List.of("no_heart_donor"), errors(rejected));
        assertEquals(List.of("x"), rejected.messages().getFirst().args());

        assertEquals(List.of("nested_custom_step"), errors(run(new ProcedureStep.Custom(NESTED, slot("a"), List.of(HEART)))));

        ProcedureResult undeclared = run(new ProcedureStep.Custom(SWAP_HEART, slot("a"),
                List.of(new ItemPayload.Implant(AnatomicaId.of("ex", "battery"), Optional.empty()))));
        assertEquals(List.of("undeclared_input"), errors(undeclared));
        assertTrue(undeclared.state().implants().isEmpty(), "Nothing from a rejected expansion is applied");
    }

    @Test
    void subStepErrorsSurfaceAtTheCustomStep() {
        ProcedureResult r = run(new ProcedureStep.Custom(SWAP_HEART, slot("zz"), List.of(HEART)));
        assertEquals(List.of("slot_unavailable"), errors(r));
        assertTrue(r.messages().stream().filter(m -> m.severity() == Severity.ERROR).allMatch(m -> m.stepIndex() == 0));
    }
}
