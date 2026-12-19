package io.github.danielosipov.anatomica.internal.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.client.gui.PickCapture;
import io.github.danielosipov.anatomica.internal.client.render.PartRenderPipeline;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import java.util.UUID;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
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
 * Renders a corpse as its owner lying on their back, with the owner's skin and the corpse body's missing parts
 * (Spike 5) plus the shared limb/attachment pipeline (Spec 11.5). The model is reset each frame and {@code young} forced off, since no living entity drives its pose.
 */
public final class CorpseRenderer extends EntityRenderer<CorpseEntity> {
    /** Vanilla's player render scale. */
    private static final float PLAYER_SCALE = 0.9375F;
    /** Lifts the lying model onto the ground, centred in the corpse hitbox. */
    private static final float GROUND_OFFSET = 0.235F;
    private static final float MODEL_PIVOT = -0.5F;
    /** Vanilla's living-entity model offset, for the upright widget pose. */
    private static final float STANDING_PIVOT = -1.501F;

    private final PlayerModel<AbstractClientPlayer> wide;
    private final PlayerModel<AbstractClientPlayer> slim;

    public CorpseRenderer(EntityRendererProvider.Context context) {
        super(context);
        wide = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        shadowRadius = 0.0F;
    }

    @Override
    public void render(CorpseEntity corpse, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffer,
            int light) {
        PlayerSkin skin = skin(corpse);
        PlayerModel<AbstractClientPlayer> model = skin.model() == PlayerSkin.Model.SLIM ? slim : wide;
        reset(model);
        BodyAppearance appearance = AnatomicaRuntime.body().resolveAppearance(corpse);
        PartRenderPipeline.Wearer wearer = new PartRenderPipeline.Wearer(corpse.owner(), skin);
        PartRenderPipeline.hideLimbs(appearance, wearer, model, true);

        pose.pushPose();
        if (PickCapture.isCapturing(corpse)) {
            // In a body widget the corpse stands like a player in the inventory, so it rotates and picks the same way.
            pose.scale(-PLAYER_SCALE, -PLAYER_SCALE, PLAYER_SCALE);
            pose.translate(0.0F, STANDING_PIVOT, 0.0F);
        } else {
            pose.translate(0.0F, GROUND_OFFSET, 0.0F);
            pose.mulPose(Axis.YP.rotationDegrees(180.0F - corpse.getYRot()));
            pose.mulPose(Axis.XP.rotationDegrees(90.0F));
            pose.scale(-PLAYER_SCALE, -PLAYER_SCALE, PLAYER_SCALE);
            pose.translate(0.0F, MODEL_PIVOT, 0.0F);
        }
        model.renderToBuffer(pose, buffer.getBuffer(RenderType.entityTranslucent(skin.texture())), light,
                OverlayTexture.NO_OVERLAY);
        // Spec 11.5: the same foreign/replacement limbs, cuboids and mod layers as on a living player.
        PartRenderPipeline.renderBody(corpse, wearer, model, pose, buffer, light, OverlayTexture.NO_OVERLAY,
                partialTick, PartRenderPipeline.NO_TINT);
        PickCapture.record(corpse, model, pose);
        pose.popPose();
        super.render(corpse, yaw, partialTick, pose, buffer, light);
    }

    @Override
    public ResourceLocation getTextureLocation(CorpseEntity corpse) {
        return skin(corpse).texture();
    }

    private static void reset(PlayerModel<AbstractClientPlayer> model) {
        model.young = false;
        model.setAllVisible(true);
        for (ModelPart part : PartRenderPipeline.modelParts(model)) {
            part.resetPose();
        }
    }

    private static PlayerSkin skin(CorpseEntity corpse) {
        return corpse.owner().map(uuid -> SkinCache.skin(uuid, corpse.ownerName()))
                .orElseGet(() -> DefaultPlayerSkin.get(new UUID(0L, 0L)));
    }
}
