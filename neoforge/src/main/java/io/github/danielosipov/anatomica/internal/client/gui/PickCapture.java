package io.github.danielosipov.anatomica.internal.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.danielosipov.anatomica.core.body.RenderBone;
import io.github.danielosipov.anatomica.core.picking.Affine;
import io.github.danielosipov.anatomica.core.picking.Box;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;

/**
 * Records the posed model boxes of the entity a {@link BodyWidgetImpl} is drawing (Spike 10). Renderers call
 * {@link #record} with their own matrices, so the boxes match what is drawn. Hidden bones are recorded too: a
 * missing limb stays pickable as a ghost.
 */
public final class PickCapture {
    /** Model units per block. */
    private static final float PIXELS_PER_BLOCK = 16.0F;

    /** One posed cube of a bone: model pixels to GUI pixels. */
    public record Captured(RenderBone bone, Affine toGui, Box box) {}

    private static Entity target;
    private static final List<Captured> CAPTURED = new ArrayList<>();

    private PickCapture() {}

    static void begin(Entity entity) {
        target = entity;
        CAPTURED.clear();
    }

    static List<Captured> end() {
        target = null;
        List<Captured> result = List.copyOf(CAPTURED);
        CAPTURED.clear();
        return result;
    }

    /** Whether this entity is being drawn by a body widget (corpses then render upright). */
    public static boolean isCapturing(Entity entity) {
        return target != null && target == entity;
    }

    /** Records the six base bones of a player model at the pose the model is rendered with. */
    public static void record(Entity entity, PlayerModel<?> model, PoseStack pose) {
        if (!isCapturing(entity)) {
            return;
        }
        record(RenderBone.HEAD, model.head, pose);
        record(RenderBone.BODY, model.body, pose);
        record(RenderBone.LEFT_ARM, model.leftArm, pose);
        record(RenderBone.RIGHT_ARM, model.rightArm, pose);
        record(RenderBone.LEFT_LEG, model.leftLeg, pose);
        record(RenderBone.RIGHT_LEG, model.rightLeg, pose);
    }

    private static void record(RenderBone bone, ModelPart part, PoseStack pose) {
        part.visit(pose, (posed, path, index, cube) -> {
            if (!path.isEmpty()) {
                return;
            }
            Matrix4f toGui = new Matrix4f(posed.pose()).scale(1.0F / PIXELS_PER_BLOCK);
            CAPTURED.add(new Captured(bone, Affine.fromColumnMajor(toGui.get(new float[16])),
                    new Box(cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ)));
        });
    }
}
