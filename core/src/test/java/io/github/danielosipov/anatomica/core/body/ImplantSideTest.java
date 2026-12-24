package io.github.danielosipov.anatomica.core.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.TestDatapack;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPackLoader;
import io.github.danielosipov.anatomica.core.deficit.DeficitConsequence.Side;
import io.github.danielosipov.anatomica.core.view.SightCover;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A clip sits on one of two brows of the head and holds gems, one of them in a slot named like the other brow. */
class ImplantSideTest {
    private static final AnatomicaId BROW = AnatomicaId.of("ex", "brow");
    private static final AnatomicaId CLIP = AnatomicaId.of("ex", "clip");
    private static final AnatomicaId GEM = AnatomicaId.of("ex", "gem");
    private static final UUID OWNER = new UUID(0L, 1L);
    private static final UUID A = new UUID(0L, 10L);
    private static final UUID B = new UUID(0L, 11L);
    private static final AnatomicaDataPack PACK = pack();

    private static AnatomicaDataPack pack() {
        List<String> errors = new ArrayList<>();
        AnatomicaDataPack pack = AnatomicaDataPackLoader.assemble(TestDatapack.withBundledBody()
                        .with("anatomica/body_patches", AnatomicaId.of("ex", "brows"), """
                                {"parts":{"anatomica:head":{"slots":{"left_brow":{"category":"ex:brow","side":"left"},
                                                                     "right_brow":{"category":"ex:brow","side":"right"}}}}}""")
                        .with("anatomica/slot_category", BROW, "{}")
                        .with("anatomica/implant", Map.of(
                                CLIP, TestFixtures.named("ex:clip", """
                                        {"kind":"extension","slot_categories":["ex:brow"],"visual":{},
                                         "provided_slots":{"middle":{"category":"ex:brow"},"right_brow":{"category":"ex:brow"}}}"""),
                                GEM, TestFixtures.named("ex:gem", """
                                        {"kind":"extension","slot_categories":["ex:brow"],"visual":{},
                                         "effects":{"dark":{"type":"anatomica:cover_sight"}}}"""))),
                AnatomicaDataPack.builtInDefault(), AnatomicaDataPackLoader.Platform.BUILT_IN, errors::add, errors::add).pack();
        assertEquals(List.of(), errors);
        return pack;
    }

    private static BodyState with(String clipSlot, String gemSlot) {
        Map<UUID, ImplantInstanceRecord> implants = new LinkedHashMap<>();
        implants.put(A, ImplantInstanceRecord.builder(A, CLIP, ImplantKind.EXTENSION, "anatomica:head#" + clipSlot).build());
        implants.put(B, ImplantInstanceRecord.builder(B, GEM, ImplantKind.EXTENSION, A + "#" + gemSlot).build());
        return BodyState.empty().withImplants(implants);
    }

    private static Map<AnatomicaId, BodySide> sides(BodyState state) {
        Map<AnatomicaId, BodySide> out = new LinkedHashMap<>();
        BodyEvaluator.evaluate(state, PACK, OWNER).appearance().visibleImplants()
                .forEach(vis -> out.put(vis.implantId(), vis.side()));
        return out;
    }

    @Test
    void anImplantIsOnTheSideOfTheImplantItSitsOn() {
        assertEquals(Map.of(CLIP, BodySide.LEFT, GEM, BodySide.LEFT), sides(with("left_brow", "middle")));
        assertEquals(Map.of(CLIP, BodySide.RIGHT, GEM, BodySide.RIGHT), sides(with("right_brow", "middle")));
    }

    @Test
    void aProvidedSlotDoesNotTakeTheSideOfABodySlotWithItsName() {
        assertEquals(Map.of(CLIP, BodySide.LEFT, GEM, BodySide.LEFT), sides(with("left_brow", "right_brow")));
    }

    @Test
    void coversFollowTheSameSide() {
        BodyState state = with("left_brow", "right_brow");
        SightCover cover = SightCover.of(PACK, state.implants(), BodyEvaluator.evaluate(state, PACK, OWNER));
        assertTrue(cover.covers(Side.LEFT) && !cover.covers(Side.RIGHT), cover.toString());
    }
}
