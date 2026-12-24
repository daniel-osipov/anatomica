package io.github.danielosipov.anatomica.core.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The {@code anatomica:procedure} action (Spec 7.7). */
class ProcedureActionTest {
    private static final AnatomicaId LEFT_EYE = CoreIds.id("left_eye");
    private static final SlotAddress SOCKET = SlotAddress.parse("anatomica:torso#socket");

    private static EffectAction.Procedure parse(String body) {
        EffectParser parser = new EffectParser(EffectTypeRegistry.builtIns(), new EffectParser.Options(id -> true, id -> true,
                false, ConditionTypeRegistry.builtIns(), (src, field, json) -> json), Set.of(), w -> { });
        EffectSet set = parser.parseImplantEffects("f.json", AnatomicaId.of("ex", "eye"), JsonParser.parseString(
                "{\"h\":{\"type\":\"anatomica:on_jump\",\"actions\":{\"op\":{\"type\":\"anatomica:procedure\"," + body
                        + "}}}}").getAsJsonObject());
        return assertInstanceOf(EffectAction.Procedure.class,
                set.hooks(EffectBlock.HookKind.JUMP).get("h").actions().get("op"));
    }

    private static void rejects(String field, String body) {
        DataValidationException ex = assertThrows(DataValidationException.class, () -> parse(body));
        assertTrue(ex.getMessage().contains("h.actions.op." + field), ex.getMessage());
    }

    @Test
    void defaultsAreSafe() {
        EffectAction.Procedure op = parse("\"steps\":[{\"type\":\"remove\",\"part\":\"anatomica:left_eye\"}]");
        assertEquals(List.of(new SurgeryStep.Remove(LEFT_EYE)), op.steps());
        assertFalse(op.allowFatal());
        assertEquals(EffectAction.Sink.DROP, op.sink());
    }

    @Test
    void everyStepKind() {
        EffectAction.Procedure op = parse("""
                "allow_fatal":true,"sink":"inventory","steps":[
                 {"type":"install","part":"anatomica:left_eye","natural":true},
                 {"type":"install","part":"anatomica:left_eye","implant":"ex:lens"},
                 {"type":"replace","part":"anatomica:left_eye","implant":"ex:lens","variant":"worn"},
                 {"type":"add_extension","slot":"anatomica:torso#socket","implant":"ex:cell","variant":"worn"},
                 {"type":"remove_extension","slot":"anatomica:torso#socket"},
                 {"type":"add_marker","marker":"ex:scar","part":"anatomica:left_eye","payload":"deep"},
                 {"type":"add_marker","marker":"ex:cursed"},
                 {"type":"remove_marker","marker":"ex:cursed"}]""");
        assertTrue(op.allowFatal());
        assertEquals(EffectAction.Sink.INVENTORY, op.sink());
        assertEquals(List.of(
                new SurgeryStep.Install(LEFT_EYE, Optional.empty()),
                new SurgeryStep.Install(LEFT_EYE, Optional.of(implant("lens", null))),
                new SurgeryStep.Replace(LEFT_EYE, Optional.of(implant("lens", "worn"))),
                new SurgeryStep.AddExtension(SOCKET, implant("cell", "worn")),
                new SurgeryStep.RemoveExtension(SOCKET),
                new SurgeryStep.AddMarker(AnatomicaId.of("ex", "scar"), Optional.of(LEFT_EYE), "deep"),
                new SurgeryStep.AddMarker(AnatomicaId.of("ex", "cursed"), Optional.empty(), ""),
                new SurgeryStep.RemoveMarker(AnatomicaId.of("ex", "cursed"), Optional.empty())), op.steps());
    }

    private static SurgeryStep.ImplantInput implant(String path, String variant) {
        return new SurgeryStep.ImplantInput(AnatomicaId.of("ex", path), Optional.ofNullable(variant));
    }

    /** One file can serve an implant that fits several slots. */
    @Test
    void anImplantCanTakeItselfOut() {
        assertEquals(List.of(new SurgeryStep.RemoveSelf()),
                parse("\"steps\":[{\"type\":\"remove_extension\",\"slot\":\"self\"}]").steps());
        rejects("steps[0].slot", "\"steps\":[{\"type\":\"add_extension\",\"slot\":\"self\",\"implant\":\"ex:cell\"}]");
    }

    @Test
    void anInstalledPartIsNamedExplicitly() {
        rejects("steps[0]", "\"steps\":[{\"type\":\"install\",\"part\":\"anatomica:left_eye\"}]");
        rejects("steps[0]", "\"steps\":[{\"type\":\"replace\",\"part\":\"anatomica:left_eye\",\"implant\":\"ex:lens\","
                + "\"natural\":true}]");
        rejects("steps[0].variant", "\"steps\":[{\"type\":\"install\",\"part\":\"anatomica:left_eye\",\"natural\":true,"
                + "\"variant\":\"worn\"}]");
    }

    @Test
    void stepsThatNeedAnInstanceAreRejected() {
        for (String type : List.of("reset_maturation", "extract", "ex:custom")) {
            rejects("steps[1].type", "\"steps\":[{\"type\":\"remove\",\"part\":\"anatomica:left_eye\"},{\"type\":\"" + type
                    + "\"}]");
        }
        rejects("steps[0].slot", "\"steps\":[{\"type\":\"remove_extension\","
                + "\"slot\":\"00000000-0000-0000-0000-000000000001#socket\"}]");
        rejects("steps[0].slot", "\"steps\":[{\"type\":\"remove_extension\",\"slot\":\"anatomica:torso\"}]");
        rejects("steps[0].slot", "\"steps\":[{\"type\":\"remove_extension\",\"slot\":\"a#b#c\"}]");
    }

    @Test
    void malformedActionsAreRejected() {
        rejects("steps", "\"sink\":\"drop\"");
        rejects("steps", "\"steps\":[]");
        rejects("steps[0]", "\"steps\":[\"remove\"]");
        rejects("sink", "\"sink\":\"hopper\",\"steps\":[{\"type\":\"remove\",\"part\":\"anatomica:left_eye\"}]");
        rejects("allow_fatal", "\"allow_fatal\":1,\"steps\":[{\"type\":\"remove\",\"part\":\"anatomica:left_eye\"}]");
    }
}
