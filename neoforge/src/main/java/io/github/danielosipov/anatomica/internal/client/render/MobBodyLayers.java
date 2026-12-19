package io.github.danielosipov.anatomica.internal.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import io.github.danielosipov.anatomica.internal.client.AnatomicaArmorLayer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.DrownedOuterLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.layers.SkeletonClothingLayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Prepares every mob renderer with a humanoid model for bodies (Spike 17). Entity type tags are not known yet when the
 * renderers load, so all of them are prepared; a mob without a body looks as before.
 */
public final class MobBodyLayers {
    private MobBodyLayers() {}

    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (EntityType<?> type : event.getEntityTypes()) {
            if (event.getRenderer(type) instanceof MobRenderer<?, ?> renderer
                    && renderer.getModel() instanceof HumanoidModel<?>) {
                installUnchecked(renderer, event.getContext());
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"}) // the caller has checked the model type
    private static void installUnchecked(MobRenderer<?, ?> renderer, EntityRendererProvider.Context context) {
        install((LivingEntityRenderer) renderer, context);
    }

    private static <T extends LivingEntity, M extends HumanoidModel<T>> void install(LivingEntityRenderer<T, M> renderer,
            EntityRendererProvider.Context context) {
        renderer.layers.replaceAll(layer -> replacement(layer, renderer, context));
        renderer.addLayer(new AnatomicaBodyLayer<>(renderer));
    }

    /** Only Vanilla's own classes are replaced; a mod's subclass keeps its behavior. */
    private static <T extends LivingEntity, M extends HumanoidModel<T>> RenderLayer<T, M> replacement(
            RenderLayer<T, M> layer, RenderLayerParent<T, M> parent, EntityRendererProvider.Context context) {
        if (layer.getClass() == HumanoidArmorLayer.class) {
            return AnatomicaArmorLayer.replacing((HumanoidArmorLayer<T, M, ?>) layer, parent, context.getModelManager());
        }
        if (layer.getClass() == ItemInHandLayer.class) {
            return new HeldItemLayer<>(parent, context.getItemInHandRenderer());
        }
        return layer;
    }

    /** Whether {@link AnatomicaBodyLayer} draws the limbs that are hidden for it. */
    public static boolean isPrepared(LivingEntityRenderer<?, ?> renderer) {
        return renderer.layers.stream().anyMatch(AnatomicaBodyLayer.class::isInstance);
    }

    /**
     * The renderer's model and those of the clothes over it, which copy its pose but not which limbs are visible.
     */
    public static List<HumanoidModel<?>> models(LivingEntityRenderer<?, ?> renderer, HumanoidModel<?> model) {
        List<HumanoidModel<?>> models = new ArrayList<>();
        models.add(model);
        for (RenderLayer<?, ?> layer : renderer.layers) {
            if (layer instanceof DrownedOuterLayer<?> outer) {
                models.add(outer.model);
            } else if (layer instanceof SkeletonClothingLayer<?, ?> clothing) {
                models.add(clothing.layerModel);
            }
        }
        return models;
    }

    /** Does not draw what a missing arm holds. Players drop it instead (Spec 9). */
    private static final class HeldItemLayer<T extends LivingEntity, M extends HumanoidModel<T>>
            extends ItemInHandLayer<T, M> {
        HeldItemLayer(RenderLayerParent<T, M> parent, ItemInHandRenderer items) {
            super(parent, items);
        }

        @Override
        protected void renderArmWithItem(LivingEntity holder, ItemStack stack, ItemDisplayContext context,
                HumanoidArm arm, PoseStack pose, MultiBufferSource buffers, int light) {
            if (BodyHolders.hasBody(holder) && AnatomicaRuntime.body().resolveAppearance(holder)
                    .isPartMissing(arm == HumanoidArm.LEFT ? CoreIds.LEFT_ARM : CoreIds.RIGHT_ARM)) {
                return;
            }
            super.renderArmWithItem(holder, stack, context, arm, pose, buffers, light);
        }
    }
}
