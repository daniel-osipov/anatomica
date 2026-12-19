package io.github.danielosipov.anatomica.core.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.M3Fixtures;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.ability.Hotkeys;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ClientDataPack;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectSet;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import io.github.danielosipov.anatomica.core.runtime.InactiveMath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ViewPlanTest {
    private static final AnatomicaId EYES = AnatomicaId.of("ex", "eyes");
    private static final AnatomicaId ZOOM = AnatomicaId.of("ex", "zoom");
    private static final AnatomicaId OPTICS = AnatomicaId.of("ex", "optics");
    private static final UUID OWNER = new UUID(0L, 1L);
    private static final UUID A = new UUID(0L, 10L);
    private static final UUID B = new UUID(0L, 11L);

    private static AnatomicaDataPack pack(String stacking) {
        return M3Fixtures.packWith(Map.of(EYES, TestFixtures.named("ex:eyes", """
                {"kind":"extension","slot_categories":["ex:torso_mount"],"stacking":"%s","effects":{
                  "wide":{"type":"anatomica:fov","multiplier":1.2},
                  "zoom":{"type":"anatomica:zoom","levels":[0.5,0.25]},
                  "optics":{"type":"anatomica:active_ability","mode":"toggle","controls":["zoom","wide"]}}}"""
                .formatted(stacking))), Map.of());
    }

    private static BodyState eyes(UUID... ids) {
        Map<UUID, ImplantInstanceRecord> out = new LinkedHashMap<>();
        for (int i = 0; i < ids.length; i++) {
            out.put(ids[i], ImplantInstanceRecord.builder(ids[i], EYES, ImplantKind.EXTENSION,
                    "anatomica:torso#" + (char) ('a' + i)).build());
        }
        return BodyState.empty().withImplants(out);
    }

    private static ViewPlan plan(AnatomicaDataPack pack, BodyState state) {
        return ViewPlan.of(pack, state, BodyEvaluator.evaluate(state, pack, OWNER));
    }

    @Test
    void fovMultipliesPerCopyAndIsLimited() {
        assertEquals(1.0, plan(pack("each"), BodyState.empty()).fov());
        assertEquals(1.2, plan(pack("each"), eyes(A)).fov(), 1e-9);
        assertEquals(1.2, plan(pack("scaled"), eyes(A, B)).fov(), 1e-9, "only the first copy contributes");
        double max = pack("each").model(io.github.danielosipov.anatomica.core.data.ModelSections.VIEW).fovMax();
        assertEquals(Math.min(1.44, max), plan(pack("each"), eyes(A, B)).fov(), 1e-9);
    }

    @Test
    void inactiveImplantsAndSwitchedOffTogglesStopBoth() {
        AnatomicaDataPack pack = pack("each");
        assertTrue(plan(pack, eyes(A)).zoom(A, ZOOM).isPresent());
        BodyState disabled = InactiveMath.disable(eyes(A), A, 0L, 10L);
        assertTrue(plan(pack, disabled).zoom(A, ZOOM).isEmpty());
        assertEquals(1.0, plan(pack, disabled).fov());
        BodyState off = Toggles.set(eyes(A), A, OPTICS, false);
        assertTrue(plan(pack, off).zoom(A, ZOOM).isEmpty());
        assertEquals(1.0, plan(pack, off).fov());
    }

    @Test
    void aClientComputesTheSamePlan() {
        AnatomicaDataPack pack = pack("each");
        AnatomicaDataPack client = ClientDataPack.fromEntries(ClientDataPack.entries(pack), w -> {
            throw new AssertionError(w);
        });
        assertEquals(plan(pack, eyes(A)).zoom(A, ZOOM), plan(client, eyes(A)).zoom(A, ZOOM));
        assertEquals(plan(pack, eyes(A)).fov(), plan(client, eyes(A)).fov());
    }

    @Test
    void aZoomTakesAHotkey() {
        Hotkeys.Outcome bound = Hotkeys.assign(pack("each"), eyes(A), A, ZOOM, Optional.of(Hotkey.parse("c")));
        assertEquals(Hotkeys.Result.OK, bound.result());
        assertEquals(Hotkeys.Result.UNKNOWN_ABILITY, Hotkeys.assign(pack("each"), eyes(A), A, AnatomicaId.of("ex", "wide"),
                Optional.of(Hotkey.parse("c"))).result());
    }

    private static EffectSet parse(String block) {
        return new EffectParser(EffectTypeRegistry.builtIns(), EffectParser.Options.ACCEPT_ALL, Set.of(), w -> { })
                .parseImplantEffects("f.json", EYES, JsonParser.parseString("{\"z\":" + block + "}").getAsJsonObject());
    }

    private static void rejected(String field, String block) {
        DataValidationException ex = assertThrows(DataValidationException.class, () -> parse(block));
        assertTrue(ex.getMessage().contains(field), ex.getMessage());
    }

    @Test
    void zoomDefaultsAndEveryField() {
        assertEquals(new EffectBlock.Zoom(List.of(0.5), false, true, Optional.empty(), OptionalInt.empty(), true, true,
                EffectBlock.ZoomOverlay.NONE, Optional.empty(), Optional.empty()),
                parse("{\"type\":\"anatomica:zoom\",\"levels\":[0.5]}").blocks().get("z"));
        assertEquals(new EffectBlock.Zoom(List.of(0.5, 0.1), true, false, Optional.of(0.3), OptionalInt.of(0), false,
                false, EffectBlock.ZoomOverlay.SPYGLASS, Optional.of(AnatomicaId.of("ex", "in")),
                Optional.of(AnatomicaId.of("ex", "out"))), parse("""
                {"type":"anatomica:zoom","levels":[0.5,0.1],"activation":"toggle","scroll":false,"sensitivity":0.3,
                 "transition_ticks":0,"hide_hand":false,"first_person_only":false,"overlay":"spyglass",
                 "sounds":{"in":"ex:in","out":"ex:out"}}""").blocks().get("z"));
        assertEquals(Optional.empty(), ((EffectBlock.Zoom) parse(
                "{\"type\":\"anatomica:zoom\",\"levels\":[0.5],\"sensitivity\":\"auto\"}").blocks().get("z")).sensitivity());
    }

    @Test
    void invalidViewBlocksNameTheField() {
        rejected("levels", "{\"type\":\"anatomica:zoom\"}");
        rejected("levels", "{\"type\":\"anatomica:zoom\",\"levels\":[]}");
        rejected("levels[1]", "{\"type\":\"anatomica:zoom\",\"levels\":[0.5,0]}");
        rejected("levels[0]", "{\"type\":\"anatomica:zoom\",\"levels\":[1.5]}");
        rejected("activation", "{\"type\":\"anatomica:zoom\",\"levels\":[0.5],\"activation\":\"press\"}");
        rejected("sensitivity", "{\"type\":\"anatomica:zoom\",\"levels\":[0.5],\"sensitivity\":-1}");
        rejected("overlay", "{\"type\":\"anatomica:zoom\",\"levels\":[0.5],\"overlay\":\"x\"}");
        rejected("sounds", "{\"type\":\"anatomica:zoom\",\"levels\":[0.5],\"sounds\":\"ex:in\"}");
        rejected("multiplier", "{\"type\":\"anatomica:fov\"}");
        rejected("multiplier", "{\"type\":\"anatomica:fov\",\"multiplier\":0}");
        rejected("requirements", "{\"type\":\"anatomica:fov\",\"multiplier\":1.1,\"requirements\":{\"predicates\":\"ex:a\"}}");
        rejected("requirements",
                "{\"type\":\"anatomica:zoom\",\"levels\":[0.5],\"requirements\":{\"predicates\":\"ex:a\"}}");
    }

    @Test
    void viewBlocksBelongToImplantsOnly() {
        EffectParser parser = new EffectParser(EffectTypeRegistry.builtIns(), EffectParser.Options.ACCEPT_ALL, Set.of(),
                w -> { });
        assertThrows(DataValidationException.class, () -> parser.parseTierEffects("f.json", "effects",
                JsonParser.parseString("{\"w\":{\"type\":\"anatomica:fov\",\"multiplier\":1.2}}").getAsJsonObject()));
        assertTrue(EffectTypeRegistry.BUILT_INS.containsAll(List.of(CoreIds.id("fov"), CoreIds.id("zoom"))));
    }
}
