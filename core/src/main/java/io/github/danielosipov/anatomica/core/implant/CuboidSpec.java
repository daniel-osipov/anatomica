package io.github.danielosipov.anatomica.core.implant;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Objects;

/**
 * One textured box of a visible implant, in model pixels in its host bone's local space (Spec 11.3).
 *
 * @param from minimum corner relative to {@code pivot}
 * @param size box extent; every component is greater than 0
 * @param texture texture resource, e.g. {@code ns:textures/entity/x.png}
 * @param pivot rotation pivot relative to the host bone's origin
 * @param rotation rotation around {@code pivot} in degrees
 * @param inflate grows the box on every side, like the skin's outer layer
 * @param center whether x is measured from the middle of the limb instead of its bone, which is beside it on an arm
 * @param mirror whether the box is modelled for the right side and drawn {@link #mirrored()} on the left
 */
public record CuboidSpec(
        String id,
        Vec3 from,
        Vec3 size,
        int u,
        int v,
        AnatomicaId texture,
        int textureWidth,
        int textureHeight,
        Vec3 pivot,
        Vec3 rotation,
        float inflate,
        boolean center,
        boolean mirror
) {
    /** A finite float triple. */
    public record Vec3(float x, float y, float z) {
        public static final Vec3 ZERO = new Vec3(0f, 0f, 0f);

        public Vec3 {
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) {
                throw new IllegalArgumentException("Expected finite numbers");
            }
        }
    }

    public CuboidSpec {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(size, "size");
        Objects.requireNonNull(texture, "texture");
        Objects.requireNonNull(pivot, "pivot");
        Objects.requireNonNull(rotation, "rotation");
        if (size.x() <= 0f || size.y() <= 0f || size.z() <= 0f) {
            throw new IllegalArgumentException("size must be greater than 0 on every axis");
        }
        if (u < 0 || v < 0) {
            throw new IllegalArgumentException("uv must be >= 0");
        }
        if (textureWidth <= 0 || textureHeight <= 0) {
            throw new IllegalArgumentException("texture_size must be greater than 0");
        }
        if (!Float.isFinite(inflate)) {
            throw new IllegalArgumentException("inflate must be finite");
        }
    }

    /** This box reflected across x = 0. The texture has to be flipped along with it. */
    public CuboidSpec mirrored() {
        return new CuboidSpec(id, new Vec3(-(from.x() + size.x()), from.y(), from.z()), size, u, v, texture, textureWidth,
                textureHeight, new Vec3(-pivot.x(), pivot.y(), pivot.z()),
                new Vec3(rotation.x(), -rotation.y(), -rotation.z()), inflate, center,
                mirror);
    }
}
