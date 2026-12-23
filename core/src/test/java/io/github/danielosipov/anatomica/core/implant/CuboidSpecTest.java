package io.github.danielosipov.anatomica.core.implant;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.implant.CuboidSpec.Vec3;
import org.junit.jupiter.api.Test;

class CuboidSpecTest {
    private static CuboidSpec hook(Vec3 from, Vec3 pivot, Vec3 rotation) {
        return new CuboidSpec("hook", from, new Vec3(2f, 5f, 1f), 3, 4, AnatomicaId.of("ex", "textures/entity/hook.png"),
                32, 16, pivot, rotation, 0.25f, true, true);
    }

    @Test
    void mirroringReflectsTheBoxAcrossX() {
        CuboidSpec right = hook(new Vec3(1f, 8f, -2f), new Vec3(-1f, 2f, 3f), new Vec3(10f, 20f, 30f));
        CuboidSpec left = right.mirrored();

        // 1..3 becomes -3..-1. A reflection keeps the turn around x and reverses the other two.
        assertEquals(hook(new Vec3(-3f, 8f, -2f), new Vec3(1f, 2f, 3f), new Vec3(10f, -20f, -30f)), left);
        assertEquals(right, left.mirrored());
    }
}
