package io.github.danielosipov.anatomica.internal.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.HitboxConfig;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import io.github.danielosipov.anatomica.internal.client.render.AnatomicaBodyLayer;
import io.github.danielosipov.anatomica.internal.client.render.MobBodyLayers;
import io.github.danielosipov.anatomica.internal.client.render.ModelTilt;
import io.github.danielosipov.anatomica.internal.client.render.PartRenderPipeline;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Vector3f;

/**
 * Hides missing (and pipeline-redrawn) limbs and outer layers of players and mobs in third person and of the own arm
 * in first person, and lowers a model that stands on no legs (Spikes 2 and 17). Visibility is restored through a
 * stack, so that nested UI renders never leak state.
 */
public final class MissingPartsClientRenderer {
    private static final Deque<SavedRenderState> RENDER_STACK = new ArrayDeque<>();

    private MissingPartsClientRenderer() {}

    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        begin(player, List.of(event.getRenderer().getModel()), AnatomicaBodyLayer.drawsFor(player),
                ModelTilt.offset(player, hitbox().leglessModelYOffset() * player.getScale(), event.getPartialTick()),
                event.getPoseStack());
    }

    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        end(event.getEntity(), event.getPoseStack());
    }

    /** Also fires for players, whose own events run around it. */
    public static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        if (event.getEntity() instanceof Mob mob && BodyHolders.hasBody(mob)
                && event.getRenderer().getModel() instanceof HumanoidModel<?> model) {
            float yOffset = hitbox().leglessMobModelYOffset(mob.getDimensions(mob.getPose()).height());
            begin(mob, MobBodyLayers.models(event.getRenderer(), model),
                    MobBodyLayers.isPrepared(event.getRenderer()) && AnatomicaBodyLayer.drawsFor(mob),
                    ModelTilt.offset(mob, yOffset, event.getPartialTick()), event.getPoseStack());
        }
    }

    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        if (event.getEntity() instanceof Mob mob) {
            end(mob, event.getPoseStack());
        }
    }

    /**
     * The name tag already follows the smaller hitbox, so the lowered pose is undone for it. Vanilla draws it last,
     * right before {@link #end} pops that pose.
     */
    public static void onRenderNameTag(RenderNameTagEvent event) {
        SavedRenderState current = RENDER_STACK.peek();
        if (current != null && current.entity() == event.getEntity()) {
            Vector3f offset = current.offset();
            event.getPoseStack().translate(-offset.x, -offset.y, -offset.z);
        }
    }

    /** @param loweredBy the offset of the model if it stands on no legs */
    private static void begin(LivingEntity entity, List<? extends HumanoidModel<?>> models, boolean redrawn,
            Vector3f loweredBy, PoseStack pose) {
        BodyAppearance appearance = AnatomicaRuntime.body().resolveAppearance(entity);
        Vector3f offset = appearance.lowered() ? loweredBy : new Vector3f();
        pose.pushPose();
        pose.translate(offset.x, offset.y, offset.z);

        List<ModelPart> bones = models.stream()
                .flatMap(model -> PartRenderPipeline.modelParts(model).stream()).toList();
        boolean[] visible = new boolean[bones.size()];
        for (int i = 0; i < visible.length; i++) {
            visible[i] = bones.get(i).visible;
        }
        RENDER_STACK.push(new SavedRenderState(entity, offset, bones, visible));

        PartRenderPipeline.Wearer wearer = PartRenderPipeline.Wearer.of(entity);
        models.forEach(model -> PartRenderPipeline.hideLimbs(appearance, wearer, model, redrawn));
    }

    private static void end(LivingEntity entity, PoseStack pose) {
        SavedRenderState saved = RENDER_STACK.peek();
        if (saved == null || saved.entity() != entity) {
            return;
        }
        RENDER_STACK.pop();
        pose.popPose();
        for (int i = 0; i < saved.visible().length; i++) {
            saved.bones().get(i).visible = saved.visible()[i];
        }
    }

    private static HitboxConfig hitbox() {
        return AnatomicaRuntime.body().dataPack(true).model(ModelSections.HITBOX);
    }

    /** Missing arms are not drawn; arms with another texture or attachments are drawn here. */
    public static void onRenderArm(RenderArmEvent event) {
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        if (PartRenderPipeline.renderFirstPersonArm(event.getPlayer(), event.getArm(), event.getPoseStack(),
                event.getMultiBufferSource(), event.getPackedLight(), partialTick)) {
            event.setCanceled(true);
        }
    }

    private record SavedRenderState(LivingEntity entity, Vector3f offset, List<ModelPart> bones, boolean[] visible) {}
}
