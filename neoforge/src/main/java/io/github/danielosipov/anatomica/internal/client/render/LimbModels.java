package io.github.danielosipov.anatomica.internal.client.render;

import java.util.function.Function;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;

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

    /** The model of the requested width, or {@code null} before the first resource load. */
    public static PlayerModel<AbstractClientPlayer> get(boolean slimArms) {
        return slimArms ? slim : wide;
    }
}
