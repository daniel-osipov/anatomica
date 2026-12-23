package io.github.danielosipov.anatomica.internal.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import org.junit.jupiter.api.Test;

/** Where the middle of a limb is, relative to the bone it turns around. */
class LimbCenterTest {
    private static ModelPart player(boolean slim) {
        return LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, slim), 64, 64).bakeRoot();
    }

    @Test
    void onlyArmsAreBesideTheirBone() {
        for (boolean slim : List.of(false, true)) {
            float arm = slim ? 0.5F : 1.0F;
            Map.of("head", 0.0F, "body", 0.0F, "left_leg", 0.0F, "right_leg", 0.0F, "left_arm", arm, "right_arm", -arm)
                    .forEach((bone, center) -> assertEquals(center, LimbModels.center(player(slim).getChild(bone)).x(),
                            1.0E-4F, bone + (slim ? " slim" : " wide")));
        }
    }

    @Test
    void aBoneWithoutABoxIsItsOwnMiddle() {
        assertEquals(0.0F, LimbModels.center(new ModelPart(List.of(), Map.of())).x());
    }
}
