package io.github.danielosipov.anatomica.internal.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** A legless model must lose its legs along its own axis, however Vanilla turns it afterwards. */
class ModelTiltTest {
    private static final float LOWERED = -0.73F;
    private static final float YAW = 30.0F;
    private static final float HITBOX_HEIGHT = 1.22F;

    /** Where a point of the standing, unlowered model ends up: our offset first, then Vanilla's rotations. */
    private static Vector3f place(Vector3f offset, Matrix4f vanilla, float modelY) {
        return new Matrix4f().translation(offset).mul(vanilla).transformPosition(new Vector3f(0.0F, modelY, 0.0F));
    }

    private static Matrix4f yaw() {
        return new Matrix4f().rotateY((float) Math.toRadians(180.0F - YAW));
    }

    private static void assertPoint(float x, float y, float z, Vector3f actual) {
        assertEquals(x, actual.x, 1.0E-4F);
        assertEquals(y, actual.y, 1.0E-4F);
        assertEquals(z, actual.z, 1.0E-4F);
    }

    @Test
    void standingModelSinks() {
        assertPoint(0.0F, 0.0F, 0.0F, place(ModelTilt.offset(LOWERED, YAW, 0.0F, false, 0.0F), yaw(), -LOWERED));
    }

    @Test
    void deadModelLiesOnTheGround() {
        Matrix4f fallen = yaw().rotateZ((float) Math.toRadians(90.0F));
        assertPoint(0.0F, 0.0F, 0.0F, place(ModelTilt.offset(LOWERED, YAW, 20.0F, false, 0.0F), fallen, -LOWERED));
    }

    @Test
    void upsideDownModelStandsOnItsHead() {
        Matrix4f flipped = yaw().translate(0.0F, HITBOX_HEIGHT + 0.1F, 0.0F).rotateZ((float) Math.PI);
        assertPoint(0.0F, HITBOX_HEIGHT + 0.1F, 0.0F,
                place(ModelTilt.offset(LOWERED, YAW, 0.0F, true, 0.0F), flipped, -LOWERED));
    }

    @Test
    void swimmingModelTurnsAroundTheMiddleOfItsHitbox() {
        float pitch = -70.0F;
        float middle = HITBOX_HEIGHT / 2.0F;
        Matrix4f swimming = yaw().translate(0.0F, middle, 0.0F).rotateX((float) Math.toRadians(pitch))
                .translate(0.0F, -middle, 0.0F);
        assertPoint(0.0F, middle, 0.0F,
                place(ModelTilt.offset(LOWERED, YAW, 0.0F, false, pitch), swimming, middle - LOWERED));
    }
}
