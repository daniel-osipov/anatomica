package io.github.danielosipov.anatomica.core.picking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.RenderBone;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PickablePartsTest {
    private static final PickableParts PARTS = PickableParts.of(AnatomicaDataPack.builtInDefault().schema());

    private static AnatomicaId id(String path) {
        return AnatomicaId.of("anatomica", path);
    }

    @Test
    void eachBoneIsOwnedByItsLimbOrRegion() {
        assertEquals(Optional.of(id("head")), PARTS.boneOwner(RenderBone.HEAD));
        assertEquals(Optional.of(id("torso")), PARTS.boneOwner(RenderBone.BODY));
        assertEquals(Optional.of(id("left_arm")), PARTS.boneOwner(RenderBone.LEFT_ARM));
        assertEquals(Optional.of(id("right_leg")), PARTS.boneOwner(RenderBone.RIGHT_LEG));
        assertEquals(Optional.empty(), PARTS.boneOwner(RenderBone.NONE));
    }

    @Test
    void markersBelongToTheirBoneAndInnerPartsAreTheRest() {
        assertEquals(List.of(id("left_eye"), id("right_eye"), id("left_ear"), id("right_ear")),
                List.copyOf(PARTS.markers(RenderBone.HEAD).keySet()));
        assertTrue(PARTS.markers(RenderBone.BODY).isEmpty());
        assertEquals(List.of(id("brain")), PARTS.innerParts(id("head")));
        assertEquals(List.of(id("heart"), id("lungs"), id("digestion"), id("skin"), id("skeleton"), id("muscles"),
                id("nervous_system")), PARTS.innerParts(id("torso")));
        assertEquals(List.of(), PARTS.innerParts(id("left_arm")));
        assertEquals(List.of(), PARTS.innerParts(id("left_eye")));
        assertEquals(Optional.of(id("torso")), PARTS.innerOwner(id("heart")));
        assertEquals(Optional.of(id("head")), PARTS.innerOwner(id("brain")));
        assertEquals(Optional.empty(), PARTS.innerOwner(id("left_eye")), "Markers are pickable, not inner");
        assertEquals(Optional.empty(), PARTS.innerOwner(id("torso")));
    }

    @Test
    void listOrderPutsMarkersAndInnerPartsAfterTheirOwnerAndCoversEveryPart() {
        List<AnatomicaId> order = PARTS.listOrder();
        assertEquals(AnatomicaDataPack.builtInDefault().schema().parts().size(), order.size());
        assertEquals(id("head"), order.getFirst());
        assertEquals(List.of(id("head"), id("left_eye"), id("right_eye"), id("left_ear"), id("right_ear"), id("brain")),
                order.subList(0, 6));
        assertEquals(id("torso"), order.get(6));
        assertEquals(0, PARTS.depth(id("torso")));
        assertEquals(1, PARTS.depth(id("heart")));
        assertEquals(1, PARTS.depth(id("left_eye")));
    }
}
