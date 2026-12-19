package io.github.danielosipov.anatomica.internal.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * 0-Mixin armor layer installed via {@code LivingEntityRenderer.layers} AT.
 * Hides chestplate sleeves on missing arms (on players it caps the exposed hollow shoulder openings),
 * and hides legging/boot parts on missing legs (best-effort).
 */
public final class AnatomicaArmorLayer<T extends LivingEntity, M extends HumanoidModel<T>, A extends HumanoidModel<T>>
        extends HumanoidArmorLayer<T, M, A> {
    private static final String RIGHT_SHOULDER_CAP = "anatomica_right_shoulder_cap";
    private static final String LEFT_SHOULDER_CAP = "anatomica_left_shoulder_cap";
    private static final CubeDeformation OUTER_ARMOR_DEFORMATION = new CubeDeformation(1.0F);

    private record ShoulderCaps(ModelPart right, ModelPart left) {}

    private final Optional<ShoulderCaps> shoulderCaps;
    /** The body being drawn; empty for a mob without one. */
    private Optional<BodyAppearance> appearance = Optional.empty();

    private AnatomicaArmorLayer(
            RenderLayerParent<T, M> parent,
            A inner,
            A outer,
            ModelManager modelManager,
            Optional<ShoulderCaps> shoulderCaps
    ) {
        super(parent, inner, outer, modelManager);
        this.shoulderCaps = shoulderCaps;
    }

    /** A mob's armor layer with the models of the vanilla one it replaces, so there are no shoulder caps. */
    public static <T extends LivingEntity, M extends HumanoidModel<T>, A extends HumanoidModel<T>>
            AnatomicaArmorLayer<T, M, A> replacing(HumanoidArmorLayer<T, M, A> vanilla, RenderLayerParent<T, M> parent,
                    ModelManager modelManager) {
        return new AnatomicaArmorLayer<>(parent, vanilla.innerModel, vanilla.outerModel, modelManager,
                Optional.empty());
    }

    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        var ctx = event.getContext();
        for (PlayerSkin.Model skin : new PlayerSkin.Model[] { PlayerSkin.Model.WIDE, PlayerSkin.Model.SLIM }) {
            if (!(event.getSkin(skin) instanceof PlayerRenderer renderer)) {
                continue;
            }
            boolean slim = skin == PlayerSkin.Model.SLIM;
            var inner = new HumanoidModel<AbstractClientPlayer>(
                    ctx.bakeLayer(slim ? ModelLayers.PLAYER_SLIM_INNER_ARMOR : ModelLayers.PLAYER_INNER_ARMOR));

            MeshDefinition outerMesh = HumanoidArmorModel.createBodyLayer(OUTER_ARMOR_DEFORMATION);
            PartDefinition bodyPart = outerMesh.getRoot().getChild("body");
            bodyPart.addOrReplaceChild(
                    RIGHT_SHOULDER_CAP,
                    CubeListBuilder.create()
                            .texOffs(38, 16)
                            .addBox(-5.0F, -1.0F, -3.0F, 3.0F, 0.0F, 6.0F, Set.of(Direction.DOWN)),
                    PartPose.ZERO
            );
            bodyPart.addOrReplaceChild(
                    LEFT_SHOULDER_CAP,
                    CubeListBuilder.create()
                            .texOffs(38, 16)
                            .addBox(2.0F, -1.0F, -3.0F, 3.0F, 0.0F, 6.0F, Set.of(Direction.DOWN)),
                    PartPose.ZERO
            );
            ModelPart outerRoot = LayerDefinition.create(outerMesh, 64, 32).bakeRoot();
            var outer = new HumanoidModel<AbstractClientPlayer>(outerRoot);
            ModelPart outerBody = outerRoot.getChild("body");
            ShoulderCaps caps = new ShoulderCaps(outerBody.getChild(RIGHT_SHOULDER_CAP),
                    outerBody.getChild(LEFT_SHOULDER_CAP));

            for (int i = 0; i < renderer.layers.size(); i++) {
                if (renderer.layers.get(i) instanceof HumanoidArmorLayer<?, ?, ?>) {
                    renderer.layers.set(i, new AnatomicaArmorLayer<>(
                            renderer, inner, outer, ctx.getModelManager(), Optional.of(caps)));
                    break;
                }
            }
        }
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            T entity,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        this.appearance = BodyHolders.hasBody(entity)
                ? Optional.of(AnatomicaRuntime.body().resolveAppearance(entity)) : Optional.empty();
        try {
            super.render(poseStack, buffer, packedLight, entity, limbSwing, limbSwingAmount,
                    partialTicks, ageInTicks, netHeadYaw, headPitch);
        } finally {
            this.appearance = Optional.empty();
        }
    }

    @Override
    protected void setPartVisibility(A model, EquipmentSlot slot) {
        super.setPartVisibility(model, slot);
        boolean chest = slot == EquipmentSlot.CHEST;
        shoulderCaps.ifPresent(caps -> {
            caps.right().visible = chest && isMissing(CoreIds.RIGHT_ARM);
            caps.left().visible = chest && isMissing(CoreIds.LEFT_ARM);
        });
        // Vanilla has just shown the parts of this slot only, so hiding the others again changes nothing.
        hideIfMissing(CoreIds.HEAD, model.head, model.hat);
        hideIfMissing(CoreIds.LEFT_ARM, model.leftArm);
        hideIfMissing(CoreIds.RIGHT_ARM, model.rightArm);
        hideIfMissing(CoreIds.LEFT_LEG, model.leftLeg);
        hideIfMissing(CoreIds.RIGHT_LEG, model.rightLeg);
    }

    private void hideIfMissing(AnatomicaId part, ModelPart... bones) {
        if (isMissing(part)) {
            for (ModelPart bone : bones) {
                bone.visible = false;
            }
        }
    }

    private boolean isMissing(AnatomicaId part) {
        return appearance.filter(a -> a.isPartMissing(part)).isPresent();
    }
}
