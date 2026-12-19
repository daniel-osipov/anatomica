package io.github.danielosipov.anatomica.spikes;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;

/**
 * Spike 3: Foreign player-origin body part rendering (3rd-person layer, left or right arm,
 * slim/wide mixing, async Mojang profile lookup + offline fallback, outer sleeve, 1st-person arm).
 */
public final class Spike3ForeignPartClient {
    private static PlayerModel<AbstractClientPlayer> wideArmModel;
    private static PlayerModel<AbstractClientPlayer> slimArmModel;

    private Spike3ForeignPartClient() {}

    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        var ctx = event.getContext();
        wideArmModel = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false);
        slimArmModel = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);

        for (PlayerSkin.Model skin : new PlayerSkin.Model[] { PlayerSkin.Model.WIDE, PlayerSkin.Model.SLIM }) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new ForeignArmLayer(renderer));
            }
        }
    }

    public static void onRenderArm(RenderArmEvent event) {
        HumanoidArm arm = event.getArm();
        SpikeState state = SpikeState.get(event.getPlayer());
        if (!state.hasForeignArmOn(arm)) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = state.foreignArmSlim() ? slimArmModel : wideArmModel;
        if (model == null) {
            return;
        }
        event.setCanceled(true);

        PlayerSkin skin = SpikeSkinCache.resolveSkin(
                state.foreignArmOwner().get(),
                state.foreignArmName().orElse("Foreign"));

        model.setAllVisible(true);
        model.attackTime = 0.0F;
        model.crouching = false;
        model.swimAmount = 0.0F;
        model.setupAnim(event.getPlayer(), 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);

        ModelPart armPart = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        ModelPart sleevePart = arm == HumanoidArm.RIGHT ? model.rightSleeve : model.leftSleeve;
        armPart.xRot = 0.0F;
        sleevePart.xRot = 0.0F;

        armPart.render(event.getPoseStack(),
                event.getMultiBufferSource().getBuffer(RenderType.entitySolid(skin.texture())),
                event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        sleevePart.render(event.getPoseStack(),
                event.getMultiBufferSource().getBuffer(RenderType.entityTranslucent(skin.texture())),
                event.getPackedLight(), OverlayTexture.NO_OVERLAY);
    }

    private static final class ForeignArmLayer
            extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

        ForeignArmLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer entity,
                float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {
            SpikeState state = SpikeState.get(entity);
            HumanoidArm arm = state.foreignArmRight() ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
            if (!state.hasForeignArmOn(arm)) {
                return;
            }
            PlayerModel<AbstractClientPlayer> foreignModel = state.foreignArmSlim() ? slimArmModel : wideArmModel;
            if (foreignModel == null) {
                return;
            }
            PlayerSkin skin = SpikeSkinCache.resolveSkin(
                    state.foreignArmOwner().get(),
                    state.foreignArmName().orElse("Foreign"));

            ModelPart parentArm = arm == HumanoidArm.RIGHT ? getParentModel().rightArm : getParentModel().leftArm;
            ModelPart parentSleeve = arm == HumanoidArm.RIGHT ? getParentModel().rightSleeve : getParentModel().leftSleeve;
            ModelPart foreignArm = arm == HumanoidArm.RIGHT ? foreignModel.rightArm : foreignModel.leftArm;
            ModelPart foreignSleeve = arm == HumanoidArm.RIGHT ? foreignModel.rightSleeve : foreignModel.leftSleeve;

            foreignArm.copyFrom(parentArm);
            foreignSleeve.copyFrom(parentSleeve);
            foreignArm.visible = true;
            foreignSleeve.visible = true;

            foreignArm.render(poseStack, buffer.getBuffer(RenderType.entitySolid(skin.texture())),
                    packedLight, OverlayTexture.NO_OVERLAY);
            foreignSleeve.render(poseStack, buffer.getBuffer(RenderType.entityTranslucent(skin.texture())),
                    packedLight, OverlayTexture.NO_OVERLAY);
        }
    }
}
