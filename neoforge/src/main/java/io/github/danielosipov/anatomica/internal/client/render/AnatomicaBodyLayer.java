package io.github.danielosipov.anatomica.internal.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Third-person layer of players and mobs running {@link PartRenderPipeline} (Spec 11.2–11.4). The limbs it redraws
 * were hidden before the render; their posed vanilla bones still carry the animation.
 */
public final class AnatomicaBodyLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    /** Vanilla's tint for an invisible player still shown to teammates ({@code LivingEntityRenderer#render}). */
    private static final int GHOST_COLOR = 0x26FFFFFF;

    AnatomicaBodyLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        LimbModels.bake(event.getEntityModels()::bakeLayer);
        CuboidModelCache.clear();
        for (PlayerSkin.Model skin : PlayerSkin.Model.values()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new AnatomicaBodyLayer<>(renderer));
            }
        }
    }

    /**
     * Whether this layer draws anything for {@code holder}: Vanilla skips the layers of spectators, and a holder who
     * is invisible to the viewer shows at most Vanilla's own glowing outline.
     */
    public static boolean drawsFor(LivingEntity holder) {
        Player viewer = Minecraft.getInstance().player;
        return !holder.isSpectator()
                && (!holder.isInvisible() || viewer != null && !holder.isInvisibleTo(viewer));
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T holder, float limbSwing,
            float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw,
            float headPitch) {
        if (!BodyHolders.hasBody(holder) || !drawsFor(holder)) {
            return;
        }
        PartRenderPipeline.renderBody(holder,
                PartRenderPipeline.Wearer.of(holder), getParentModel(),
                pose, buffers, light, LivingEntityRenderer.getOverlayCoords(holder, 0.0F), partialTick,
                holder.isInvisible() ? GHOST_COLOR : PartRenderPipeline.NO_TINT);
    }
}
