package io.github.danielosipov.anatomica.internal.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Function;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import org.joml.Vector3f;

/**
 * Wide and slim player models used to draw single limbs with another texture (Spike 3): foreign skins, replacement
 * textures, first-person arms and body part items. Re-baked on every resource reload.
 */
public final class LimbModels {
    private static volatile PlayerModel<AbstractClientPlayer> wide;
    private static volatile PlayerModel<AbstractClientPlayer> slim;

    private LimbModels() {}

    public static void bake(Function<ModelLayerLocation, ModelPart> baker) {
        wide = new PlayerModel<>(baker.apply(ModelLayers.PLAYER), false);
        slim = new PlayerModel<>(baker.apply(ModelLayers.PLAYER_SLIM), true);
    }

    /**
     * The middle of {@code bone}'s box in model pixels, seen from the bone. An arm turns around a point beside its middle,
     * and how far beside depends on its width.
     */
    static Vector3f center(ModelPart bone) {
        Vector3f center = new Vector3f();
        bone.visit(new PoseStack(), (pose, path, index, cube) -> {
            if (path.isEmpty() && index == 0) {
                center.set(cube.minX + cube.maxX, cube.minY + cube.maxY, cube.minZ + cube.maxZ).div(2.0F);
            }
        });
        return center;
    }

    /** The model of the requested width, or {@code null} before the first resource load. */
    public static PlayerModel<AbstractClientPlayer> get(boolean slimArms) {
        return slimArms ? slim : wide;
    }
}
