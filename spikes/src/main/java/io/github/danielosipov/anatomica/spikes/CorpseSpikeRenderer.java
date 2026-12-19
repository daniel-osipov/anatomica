package io.github.danielosipov.anatomica.spikes;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.UUID;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;

/**
 * Spike 5 (client): Asset-free lying player model renderer for {@link CorpseSpikeEntity}.
 */
public final class CorpseSpikeRenderer extends EntityRenderer<CorpseSpikeEntity> {
    private final PlayerModel<AbstractClientPlayer> wideModel;
    private final PlayerModel<AbstractClientPlayer> slimModel;

    public CorpseSpikeRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.wideModel = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        this.slimModel = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        this.wideModel.young = false;
        this.slimModel.young = false;
        this.shadowRadius = 0.0F;
    }

    @Override
    public void render(CorpseSpikeEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        PlayerSkin skin = resolveSkin(entity);
        PlayerModel<AbstractClientPlayer> model =
                skin.model() == PlayerSkin.Model.SLIM ? slimModel : wideModel;

        resetModelPose(model);
        model.young = false;
        model.setAllVisible(true);
        int mask = entity.getMissingMask();
        if ((mask & 1) != 0) {
            model.leftArm.visible = false;
            model.leftSleeve.visible = false;
        }
        if ((mask & (1 << 1)) != 0) {
            model.rightArm.visible = false;
            model.rightSleeve.visible = false;
        }
        if ((mask & (1 << 2)) != 0) {
            model.leftLeg.visible = false;
            model.leftPants.visible = false;
        }
        if ((mask & (1 << 3)) != 0) {
            model.rightLeg.visible = false;
            model.rightPants.visible = false;
        }

        poseStack.pushPose();
        // Lie flat on back atop the ground block, centered in the 1.6 x 0.35 corpse hitbox.
        poseStack.translate(0.0F, 0.235F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - entity.getYRot()));
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
        poseStack.scale(-0.9375F, -0.9375F, 0.9375F);
        poseStack.translate(0.0F, -0.5F, 0.0F);
        var vc = buffer.getBuffer(RenderType.entityTranslucent(skin.texture()));
        model.renderToBuffer(poseStack, vc, packedLight, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(CorpseSpikeEntity entity) {
        return resolveSkin(entity).texture();
    }

    private static void resetModelPose(PlayerModel<AbstractClientPlayer> model) {
        model.head.resetPose();
        model.hat.resetPose();
        model.body.resetPose();
        model.jacket.resetPose();
        model.leftArm.resetPose();
        model.leftSleeve.resetPose();
        model.rightArm.resetPose();
        model.rightSleeve.resetPose();
        model.leftLeg.resetPose();
        model.leftPants.resetPose();
        model.rightLeg.resetPose();
        model.rightPants.resetPose();
    }

    private static PlayerSkin resolveSkin(CorpseSpikeEntity entity) {
        if (entity.getOwnerUuid().isPresent()) {
            return SpikeSkinCache.resolveSkin(entity.getOwnerUuid().get(), entity.getOwnerName());
        }
        return DefaultPlayerSkin.get(new UUID(0L, 0L));
    }
}
