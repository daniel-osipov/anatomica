package io.github.danielosipov.anatomica.internal.client.render;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Drowned;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Turns the offset of a lowered model the way Vanilla will turn the model. The offset is applied before
 * {@code LivingEntityRenderer#setupRotations} runs, but must point along the model's own axis: otherwise a dying or
 * upside-down legless mob or player sinks into the ground.
 */
public final class ModelTilt {
    private static final float FALLEN_DEGREES = 90.0F;

    private ModelTilt() {}

    /** The offset for {@code entity} in world axes, for a model lowered by {@code yOffset}. */
    public static Vector3f offset(LivingEntity entity, float yOffset, float partialTick) {
        float swim = entity instanceof Drowned ? entity.getSwimAmount(partialTick) : 0.0F;
        return offset(yOffset, Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot),
                entity.deathTime > 0 ? entity.deathTime + partialTick : 0.0F,
                LivingEntityRenderer.isEntityUpsideDown(entity),
                swim > 0.0F ? Mth.lerp(swim, 0.0F, -10.0F - entity.getXRot()) : 0.0F);
    }

    /**
     * Mirrors the rotations of {@code LivingEntityRenderer#setupRotations} and {@code DrownedRenderer#setupRotations}.
     *
     * @param deathTime ticks since death including the partial tick, 0 while alive
     * @param swimPitch degrees a swimming drowned is turned
     */
    static Vector3f offset(float yOffset, float bodyYaw, float deathTime, boolean upsideDown, float swimPitch) {
        Quaternionf rotation = new Quaternionf().rotateY((180.0F - bodyYaw) * Mth.DEG_TO_RAD);
        if (deathTime > 0.0F) {
            float fallen = Math.min(1.0F, Mth.sqrt((deathTime - 1.0F) / 20.0F * 1.6F));
            rotation.rotateZ(fallen * FALLEN_DEGREES * Mth.DEG_TO_RAD);
        } else if (upsideDown) {
            rotation.rotateZ(Mth.PI);
        }
        rotation.rotateX(swimPitch * Mth.DEG_TO_RAD);
        return rotation.transform(new Vector3f(0.0F, yOffset, 0.0F));
    }
}
