package io.github.danielosipov.anatomica.example;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/**
 * Client half of the example: an API-only ability key, HUD element and body part render layer (Spec 13, 17.2). The arm blade's JSON
 * cuboid draws the housing; this layer draws the extended blade, and retracts it while the implant is disabled.
 */
@EventBusSubscriber(modid = AnatomicaExampleMod.MOD_ID, value = Dist.CLIENT)
public final class ExampleClient {
    static final ResourceLocation ARM_BLADE = ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID, "arm_blade");
    /** Vanilla's held-item placement relative to the arm bone (mirrors {@code ItemInHandLayer}). */
    private static final float HAND_SIDE_OFFSET = 1.0F / 16.0F;
    private static final float HAND_Y = 0.125F;
    private static final float HAND_Z = -0.625F;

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

    private static void renderBlade(BodyPartRenderContext context) {
        VisibleImplant blade = context.implant().orElseThrow();
        if (blade.inactive()) {
            return;
        }
        boolean left = blade.hostPartId().equals(BodyParts.LEFT_ARM);
        PoseStack pose = context.poseStack();
        pose.mulPose(Axis.XP.rotationDegrees(-90.0F));
        pose.mulPose(Axis.YP.rotationDegrees(180.0F));
        pose.translate(left ? -HAND_SIDE_OFFSET : HAND_SIDE_OFFSET, HAND_Y, HAND_Z);
        Minecraft.getInstance().getItemRenderer().renderStatic(new ItemStack(Items.IRON_SWORD),
                left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                context.packedLight(), context.packedOverlay(), pose, context.bufferSource(), null, 0);
    }
}
