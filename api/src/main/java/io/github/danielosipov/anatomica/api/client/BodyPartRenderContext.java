package io.github.danielosipov.anatomica.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.Side;
import io.github.danielosipov.anatomica.api.body.VisibleImplant;
import java.util.Optional;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.ApiStatus;

/**
 * One call of a {@link BodyPartRenderLayer}. Valid only during that call.
 */
@ApiStatus.NonExtendable
public interface BodyPartRenderContext {
    /**
     * Returns the body holder being rendered: a player, a corpse or a mob.
     *
     * @return the rendered entity
     */
    Entity entity();

    /**
     * Returns the holder's body. For other players, corpses and mobs this is an appearance-only view (see
     * {@link BodyView#isAppearanceOnly()}), so use {@link BodyView#visibleImplants()} rather than
     * {@link BodyView#implants()}.
     *
     * @return the body view
     */
    BodyView body();

    /**
     * Returns the body part whose bone is being drawn on: the registered part, or the implant's host part.
     *
     * @return the body part ID
     */
    ResourceLocation partId();

    /**
     * Returns the implant this call is for, when the layer was registered with
     * {@link RegisterBodyPartLayersEvent#forImplant}; empty for part layers.
     *
     * @return the visible implant, if any
     */
    Optional<VisibleImplant> implant();

    /**
     * Returns the posed model bone. Its transform is already applied to {@link #poseStack()}; read its rotation
     * but do not render it or change it.
     *
     * @return the bone
     */
    ModelPart bone();

    /**
     * Returns where the middle of the drawn limb is, seen from the bone, in model pixels (16 per block) along x. Head, torso
     * and legs turn around their middle, so this is 0. An arm's is beside its bone, by a distance that depends on whether
     * the arm drawn here is slim or wide.
     *
     * @return x of the limb's middle; divide by 16 to translate {@link #poseStack()}
     */
    default float limbCenterX() {
        return 0.0F;
    }

    /**
     * Returns the side the drawn thing is on: that of the implant's slot, or else of the body part. An implant in a slot of
     * another implant is on the side of that one.
     *
     * @return the side; {@link Side#NONE} in the middle of the body
     */
    default Side side() {
        return Side.NONE;
    }

    /**
     * Draws {@code model} on the middle of the limb ({@link #limbCenterX()}), mirrored if this is the other side than the
     * one it was made for. The pose stack is the same afterwards, so call it once per model. Faces are drawn from both
     * sides, because mirroring turns them around.
     *
     * @param model the model, in the bone's space with x = 0 in the middle of the limb
     * @param texture the texture, with either opaque or fully transparent pixels
     * @param modelledFor the side it was made for; {@link Side#NONE} to never mirror it
     */
    default void render(ModelPart model, ResourceLocation texture, Side modelledFor) {
        PoseStack pose = poseStack();
        pose.pushPose();
        pose.translate(limbCenterX() / 16.0F, 0.0F, 0.0F);
        if (side() != Side.NONE && modelledFor != Side.NONE && side() != modelledFor) {
            pose.scale(-1.0F, 1.0F, 1.0F);
        }
        model.render(pose, bufferSource().getBuffer(RenderType.entityCutoutNoCull(texture)), packedLight(), packedOverlay());
        pose.popPose();
    }

    /**
     * Returns the pose stack, already in the bone's space. Every layer gets its own copy of the pose, so push and pop only
     * between several things of one layer.
     *
     * @return the pose stack
     */
    PoseStack poseStack();

    /**
     * Returns the buffers to draw into.
     *
     * @return the buffer source
     */
    MultiBufferSource bufferSource();

    /**
     * Returns the packed light of the entity.
     *
     * @return packed light coordinates
     */
    int packedLight();

    /**
     * Returns the packed overlay (hurt flash) of the entity.
     *
     * @return packed overlay coordinates
     */
    int packedOverlay();

    /**
     * Returns the partial tick of the frame.
     *
     * @return partial tick between 0 and 1
     */
    float partialTick();

    /**
     * Returns whether this is the first-person hand of the local player.
     *
     * @return {@code true} in first person
     */
    boolean firstPerson();
}
