package io.github.danielosipov.anatomica.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.VisibleImplant;
import java.util.Optional;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/**
 * One call of a {@link BodyPartRenderLayer}. Valid only during that call.
 */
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
     * Returns the pose stack, already in the bone's space. Push and pop around your own changes.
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
