package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.deficit.DeficitProfile;
import io.github.danielosipov.anatomica.core.body.HitboxConfig.PoseDimensions;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Pure-Java locomotion modifier, pose selection, hitbox scaling, and hop-impulse policy.
 */
public final class LocomotionPolicy {
    private static final double MIN_HORIZ_LOOK_LEN_SQR = 1.0E-4;

    private LocomotionPolicy() {}

    /**
     * Pose candidates chosen for legless clearance.
     */
    public enum LocomotionPose {
        STANDING,
        CROUCHING,
        SWIMMING
    }

    /**
     * Desired locomotion modifiers and sprint permission for an evaluated body.
     */
    public record LocomotionDecision(
            OptionalDouble movementSpeedMultiplier,
            OptionalDouble jumpStrengthMultiplier,
            boolean allowSprint
    ) {
        public static final LocomotionDecision NONE =
                new LocomotionDecision(OptionalDouble.empty(), OptionalDouble.empty(), true);
    }

    /**
     * Scaled entity dimensions derived from {@link HitboxConfig}.
     */
    public record ScaledDimensions(float width, float height, float eyeHeight) {}

    /**
     * Horizontal hop impulse vector in world XZ units.
     */
    public record HopImpulse(double x, double z) {
        public static final HopImpulse ZERO = new HopImpulse(0.0, 0.0);

        public boolean isZero() {
            return x == 0.0 && z == 0.0;
        }
    }

    /** Movement modifiers of the active {@code anatomica:locomotion} deficit profile (Spec 9.6). */
    public static LocomotionDecision evaluateModifiers(
            DeficitProfile deficits,
            HoppingConfig hopping,
            boolean suspended
    ) {
        Objects.requireNonNull(deficits, "deficits");
        Objects.requireNonNull(hopping, "hopping");
        if (suspended || deficits.locomotion().isEmpty()) {
            return LocomotionDecision.NONE;
        }
        return switch (deficits.locomotion().get()) {
            case BOTH_LEGS_MISSING -> {
                var both = hopping.bothLegsMissing();
                yield new LocomotionDecision(
                        OptionalDouble.of(both.movementSpeedMultiplier()),
                        OptionalDouble.of(both.jumpStrengthMultiplier()),
                        both.allowSprint()
                );
            }
            case ONE_LEG_MISSING -> {
                var one = hopping.oneLegMissing();
                yield new LocomotionDecision(
                        OptionalDouble.of(one.movementSpeedMultiplier()),
                        OptionalDouble.empty(),
                        one.allowSprint()
                );
            }
        };
    }

    public static ScaledDimensions scaledDimensions(HitboxConfig hitbox, String poseName, float scale) {
        Objects.requireNonNull(hitbox, "hitbox");
        Objects.requireNonNull(poseName, "poseName");
        PoseDimensions dims = hitbox.dimensionsForPose(poseName);
        return new ScaledDimensions(dims.width() * scale, dims.height() * scale, dims.eyeHeight() * scale);
    }

    /** The hitbox of a legless mob from its full one, which already contains its scale and baby size. */
    public static ScaledDimensions leglessMobDimensions(HitboxConfig hitbox, float width, float height,
            float eyeHeight) {
        Objects.requireNonNull(hitbox, "hitbox");
        return new ScaledDimensions(width, height * hitbox.mobHeightFactor(), eyeHeight * hitbox.mobHeightFactor());
    }

    /**
     * Returns the forced pose for a legless non-special holder, or empty when Anatomica should
     * release any previously owned forced pose.
     */
    public static Optional<LocomotionPose> selectForcedPose(
            boolean legless,
            boolean specialPose,
            boolean wantsCrouch,
            boolean standingFits,
            boolean crouchingFits
    ) {
        if (!legless || specialPose) {
            return Optional.empty();
        }
        if (!wantsCrouch && standingFits) {
            return Optional.of(LocomotionPose.STANDING);
        }
        if (crouchingFits) {
            return Optional.of(LocomotionPose.CROUCHING);
        }
        return Optional.of(LocomotionPose.SWIMMING);
    }

    public static HopImpulse hopImpulse(
            boolean legless,
            boolean suspended,
            HoppingConfig hopping,
            double lookX,
            double lookZ
    ) {
        Objects.requireNonNull(hopping, "hopping");
        if (!legless || suspended) {
            return HopImpulse.ZERO;
        }
        double impulse = hopping.bothLegsMissing().hopForwardImpulse();
        if (impulse == 0.0) {
            return HopImpulse.ZERO;
        }
        double lenSqr = lookX * lookX + lookZ * lookZ;
        if (lenSqr <= MIN_HORIZ_LOOK_LEN_SQR) {
            return HopImpulse.ZERO;
        }
        double invLen = 1.0 / Math.sqrt(lenSqr);
        return new HopImpulse(lookX * invLen * impulse, lookZ * invLen * impulse);
    }
}
