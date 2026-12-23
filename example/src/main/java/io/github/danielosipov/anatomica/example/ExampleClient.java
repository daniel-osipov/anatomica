package io.github.danielosipov.anatomica.example;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.VisibleImplant;
import io.github.danielosipov.anatomica.api.client.BodyPartRenderContext;
import io.github.danielosipov.anatomica.api.client.HudElement;
import io.github.danielosipov.anatomica.api.client.RegisterAbilityKeysEvent;
import io.github.danielosipov.anatomica.api.client.RegisterBodyPartLayersEvent;
import io.github.danielosipov.anatomica.api.client.RegisterHudElementsEvent;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/**
 * Client half of the example: an API-only ability key, HUD element and body part render layer (Spec 13, 17.2). The arm blade's JSON
 * cuboids draw the housing; this layer draws the extended blade, and retracts it while the implant is disabled.
 */
@EventBusSubscriber(modid = AnatomicaExampleMod.MOD_ID, value = Dist.CLIENT)
public final class ExampleClient {
    static final ResourceLocation ARM_BLADE = ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID, "arm_blade");
    private static final ResourceLocation BLADE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID, "textures/entity/arm_blade.png");
    private static final ModelPart BLADE = bakeBlade();
    private static final float PIXELS_PER_BLOCK = 16.0F;

    /** Activates the cyber arm's overdrive; unbound, so that it takes no key from anyone. */
    private static final KeyMapping OVERDRIVE = new KeyMapping("key.anatomica_example.overdrive",
            InputConstants.UNKNOWN.getValue(), "key.categories.anatomica_example");

    private ExampleClient() {}

    @SubscribeEvent
    static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OVERDRIVE);
    }

    @SubscribeEvent
    static void onRegisterAbilityKeys(RegisterAbilityKeysEvent event) {
        event.register(OVERDRIVE, ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID, "overdrive"));
    }

    @SubscribeEvent
    static void onRegisterLayers(RegisterBodyPartLayersEvent event) {
        event.forImplant(ARM_BLADE, ExampleClient::renderBlade);
    }

    /** Between the built-in resource bars and the notifications (Spec 13). */
    @SubscribeEvent
    static void onRegisterHudElements(RegisterHudElementsEvent event) {
        event.register(ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID, "implant_count"),
                RegisterHudElementsEvent.RESOURCES_WEIGHT + 1, new ImplantCount());
    }

    /** How many implants the player carries. */
    private static final class ImplantCount implements HudElement {
        private static final int WHITE = 0xFFFFFFFF;

        private static Component text(BodyView body) {
            return Component.translatable("anatomica_example.hud.implants", body.implants().size());
        }

        @Override
        public boolean isVisible(BodyView body) {
            return !body.implants().isEmpty();
        }

        @Override
        public int width(BodyView body) {
            return Minecraft.getInstance().font.width(text(body));
        }

        @Override
        public int height(BodyView body) {
            return Minecraft.getInstance().font.lineHeight;
        }

        @Override
        public void render(GuiGraphics graphics, BodyView body, int x, int y, int width) {
            graphics.drawString(Minecraft.getInstance().font, text(body), x, y, WHITE);
        }
    }

    /** The blade and its tip, modelled for the right arm like the cuboids of the housing, from the middle of the limb. */
    private static ModelPart bakeBlade() {
        MeshDefinition mesh = new MeshDefinition();
        CubeDeformation thin = new CubeDeformation(-0.2F);
        mesh.getRoot().addOrReplaceChild("blade", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-3.4F, 9.0F, -1.5F, 1.0F, 9.0F, 3.0F, thin)
                .texOffs(32, 0).addBox(-3.4F, 17.6F, -0.5F, 1.0F, 2.0F, 1.0F, thin), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    private static void renderBlade(BodyPartRenderContext context) {
        VisibleImplant implant = context.implant().orElseThrow();
        if (implant.inactive()) {
            return;
        }
        PoseStack pose = context.poseStack();
        pose.pushPose();
        pose.translate(context.limbCenterX() / PIXELS_PER_BLOCK, 0.0F, 0.0F);
        if (implant.hostPartId().equals(BodyParts.LEFT_ARM)) {
            pose.scale(-1.0F, 1.0F, 1.0F);
        }
        BLADE.render(pose, context.bufferSource().getBuffer(RenderType.entityCutoutNoCull(BLADE_TEXTURE)),
                context.packedLight(), context.packedOverlay());
        pose.popPose();
    }
}
