package io.github.danielosipov.anatomica.core.body;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Data-driven hitbox and model-offset configuration loaded from {@code model/hitbox.json}.
 *
 * @param mobHeightFactor what is left of a legless mob's own height, in (0, 1]; mobs have no pose table
 */
public record HitboxConfig(
        float leglessModelYOffset,
        float mobHeightFactor,
        Map<String, PoseDimensions> leglessPoses
) {
    public static final String STANDING_POSE = "standing";

    public HitboxConfig {
        if (!Float.isFinite(leglessModelYOffset)) {
            throw new IllegalArgumentException("leglessModelYOffset must be finite, got " + leglessModelYOffset);
        }
        if (!(mobHeightFactor > 0.0F && mobHeightFactor <= 1.0F)) {
            throw new IllegalArgumentException("mobHeightFactor must be in (0, 1], got " + mobHeightFactor);
        }
        Objects.requireNonNull(leglessPoses, "leglessPoses");
        if (!leglessPoses.containsKey(STANDING_POSE)) {
            throw new IllegalArgumentException("HitboxConfig must define a '" + STANDING_POSE + "' pose");
        }
        leglessPoses = Collections.unmodifiableMap(new LinkedHashMap<>(leglessPoses));
    }

    /**
     * Returns legless dimensions for the given pose name, falling back to {@code standing}.
     */
    public PoseDimensions dimensionsForPose(String poseName) {
        Objects.requireNonNull(poseName, "poseName");
        PoseDimensions dims = leglessPoses.get(poseName);
        return dims != null ? dims : leglessPoses.get(STANDING_POSE);
    }

    /** How far a legless mob's model sinks: by what its hitbox loses, so both end at the same height. */
    public float leglessMobModelYOffset(float fullHeight) {
        return (mobHeightFactor - 1.0F) * fullHeight;
    }

    /**
     * Unscaled entity dimensions for a single player pose.
     */
    public record PoseDimensions(float width, float height, float eyeHeight) {
        public PoseDimensions {
            if (!Float.isFinite(width) || !Float.isFinite(height) || !Float.isFinite(eyeHeight)
                    || width <= 0.0F || height <= 0.0F || eyeHeight <= 0.0F) {
                throw new IllegalArgumentException("PoseDimensions must be finite and positive");
            }
        }
    }
}
