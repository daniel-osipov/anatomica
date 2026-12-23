package io.github.danielosipov.anatomica.internal.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.body.PartKind;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.client.SkinCache;
import io.github.danielosipov.anatomica.internal.content.AnatomicaContent;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import org.joml.Vector3f;

/**
 * Draws arm and leg body part items as a 3D limb with the origin player's skin, slim or wide (Spec 12). Organs keep
 * the flat placeholder model: the {@code anatomica:limb} item property switches only limbs to the
 * {@code builtin/entity} model {@code body_part_limb}, whose JSON holds the display transforms.
 */
public final class BodyPartItemRenderer extends BlockEntityWithoutLevelRenderer {
    public static final ResourceLocation LIMB_PROPERTY = ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "limb");
    private static final UUID NO_OWNER = new UUID(0L, 0L);
    private static final float PIXELS_PER_BLOCK = 16.0F;
    private static BodyPartItemRenderer instance;

    private BodyPartItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (instance == null) {
                    instance = new BodyPartItemRenderer();
                }
                return instance;
            }
        }, AnatomicaContent.BODY_PART_ITEM.get());
    }

    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(AnatomicaContent.BODY_PART_ITEM.get(), LIMB_PROPERTY,
                (stack, level, entity, seed) -> limbOf(stack).isPresent() ? 1.0F : 0.0F));
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
            int light, int overlay) {
        Optional<Limb> limb = limbOf(stack);
        if (limb.isEmpty()) {
            return;
        }
        // Spec 11.4: mob origins have no skin of their own yet.
        PlayerSkin skin = stack.get(AnatomicaContent.ORIGIN.get()) instanceof PartOrigin.PlayerOrigin player
                ? SkinCache.skin(player.playerId(), player.playerName().orElse(""))
                : DefaultPlayerSkin.get(NO_OWNER);
        // The skin texture decides the arm width, whatever model the donor had.
        PlayerModel<AbstractClientPlayer> model = LimbModels.get(skin.model() == PlayerSkin.Model.SLIM);
        if (model == null) {
            return;
        }
        ModelPart bone = limb.get().bone(model);
        Vector3f center = LimbModels.center(bone);
        pose.pushPose();
        // Item space is a unit cube; model space has y and z flipped (as vanilla's shield and trident items).
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.scale(1.0F, -1.0F, -1.0F);
        pose.translate(-center.x() / PIXELS_PER_BLOCK, -center.y() / PIXELS_PER_BLOCK, -center.z() / PIXELS_PER_BLOCK);
        for (ModelPart part : new ModelPart[] {bone, limb.get().playerOuter(model)}) {
            part.resetPose();
            part.x = 0.0F;
            part.y = 0.0F;
            part.z = 0.0F;
            part.visible = true;
            part.render(pose, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light, overlay);
            part.resetPose();
        }
        pose.popPose();
    }

    /** The limb of the stack's body part; empty for organs and systems, whose bone only says where they sit. */
    private static Optional<Limb> limbOf(ItemStack stack) {
        ResourceLocation partId = stack.get(AnatomicaContent.BODY_PART.get());
        if (partId == null) {
            return Optional.empty();
        }
        return AnatomicaRuntime.body().dataPack(true).schema().part(IdConvert.toCore(partId))
                .filter(part -> part.kind() == PartKind.LIMB).map(PartDefinition::renderBone).flatMap(Limb::of);
    }
}
