package io.github.danielosipov.anatomica.spikes;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/**
 * Spike 2: Client-side hiding of missing limbs (1st/3rd person), downward offset when legless,
 * and best-effort chestplate sleeve hiding via visibility-only AT on {@code LivingEntityRenderer.layers}.
 */
public final class Spike2MissingPartsClient {
    private static boolean pushedPose = false;
    private static boolean prevLeftArm, prevLeftSleeve, prevRightArm, prevRightSleeve;
    private static boolean prevLeftLeg, prevLeftPants, prevRightLeg, prevRightPants;

    private Spike2MissingPartsClient() {}

    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : new PlayerSkin.Model[] { PlayerSkin.Model.WIDE, PlayerSkin.Model.SLIM }) {
            if (!(event.getSkin(skin) instanceof PlayerRenderer renderer)) {
                continue;
            }
            boolean slim = skin == PlayerSkin.Model.SLIM;
            var ctx = event.getContext();
            var inner = new HumanoidModel<AbstractClientPlayer>(
                    ctx.bakeLayer(slim ? ModelLayers.PLAYER_SLIM_INNER_ARMOR : ModelLayers.PLAYER_INNER_ARMOR));
            var outer = new HumanoidModel<AbstractClientPlayer>(
                    ctx.bakeLayer(slim ? ModelLayers.PLAYER_SLIM_OUTER_ARMOR : ModelLayers.PLAYER_OUTER_ARMOR));
            for (int i = 0; i < renderer.layers.size(); i++) {
                if (renderer.layers.get(i) instanceof HumanoidArmorLayer<?, ?, ?>) {
                    renderer.layers.set(i, new ArmAwareArmorLayer(renderer, inner, outer, ctx.getModelManager()));
                    break;
                }
            }
        }
    }

    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        SpikeState state = SpikeState.get(player);
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();

        prevLeftArm = model.leftArm.visible;
        prevLeftSleeve = model.leftSleeve.visible;
        prevRightArm = model.rightArm.visible;
        prevRightSleeve = model.rightSleeve.visible;
        prevLeftLeg = model.leftLeg.visible;
        prevLeftPants = model.leftPants.visible;
        prevRightLeg = model.rightLeg.visible;
        prevRightPants = model.rightPants.visible;

        if (state.missingLeftArm() || state.hasForeignArmOn(HumanoidArm.LEFT)) {
            model.leftArm.visible = false;
            model.leftSleeve.visible = false;
        }
        if (state.missingRightArm() || state.hasForeignArmOn(HumanoidArm.RIGHT)) {
            model.rightArm.visible = false;
            model.rightSleeve.visible = false;
        }
        if (state.missingLeftLeg()) {
            model.leftLeg.visible = false;
            model.leftPants.visible = false;
        }
        if (state.missingRightLeg()) {
            model.rightLeg.visible = false;
            model.rightPants.visible = false;
        }

        pushedPose = false;
        if (state.bothLegsMissing()) {
            float scale = (float) player.getAttributeValue(Attributes.SCALE);
            event.getPoseStack().pushPose();
            event.getPoseStack().translate(0.0F, -0.6875F * scale, 0.0F);
            pushedPose = true;
        }
    }

    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        if (pushedPose) {
            event.getPoseStack().popPose();
            pushedPose = false;
        }
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        model.leftArm.visible = prevLeftArm;
        model.leftSleeve.visible = prevLeftSleeve;
        model.rightArm.visible = prevRightArm;
        model.rightSleeve.visible = prevRightSleeve;
        model.leftLeg.visible = prevLeftLeg;
        model.leftPants.visible = prevLeftPants;
        model.rightLeg.visible = prevRightLeg;
        model.rightPants.visible = prevRightPants;
    }

    public static void onRenderArm(RenderArmEvent event) {
        SpikeState state = SpikeState.get(event.getPlayer());
        if (event.getArm() == HumanoidArm.LEFT && state.missingLeftArm()) {
            event.setCanceled(true);
        } else if (event.getArm() == HumanoidArm.RIGHT && state.missingRightArm()) {
            event.setCanceled(true);
        }
    }

    private static final class ArmAwareArmorLayer extends HumanoidArmorLayer<
            AbstractClientPlayer, PlayerModel<AbstractClientPlayer>, HumanoidModel<AbstractClientPlayer>> {
        private AbstractClientPlayer currentPlayer;

        ArmAwareArmorLayer(
                RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                HumanoidModel<AbstractClientPlayer> inner,
                HumanoidModel<AbstractClientPlayer> outer,
                ModelManager modelManager
        ) {
            super(parent, inner, outer, modelManager);
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer entity,
                float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {
            this.currentPlayer = entity;
            try {
                super.render(poseStack, buffer, packedLight, entity, limbSwing, limbSwingAmount,
                        partialTicks, ageInTicks, netHeadYaw, headPitch);
            } finally {
                this.currentPlayer = null;
            }
        }

        @Override
        protected void setPartVisibility(HumanoidModel<AbstractClientPlayer> model, EquipmentSlot slot) {
            super.setPartVisibility(model, slot);
            if (slot == EquipmentSlot.CHEST && currentPlayer != null) {
                SpikeState state = SpikeState.get(currentPlayer);
                if (state.missingLeftArm()) {
                    model.leftArm.visible = false;
                }
                if (state.missingRightArm()) {
                    model.rightArm.visible = false;
                }
            }
        }
    }
}
