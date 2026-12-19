package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.data.ModelSections;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.LocomotionPolicy.HopImpulse;
import io.github.danielosipov.anatomica.core.body.LocomotionPolicy.LocomotionDecision;
import io.github.danielosipov.anatomica.core.body.LocomotionPolicy.LocomotionPose;
import io.github.danielosipov.anatomica.core.body.LocomotionPolicy.ScaledDimensions;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LocomotionPolicyTest {
    private static final AnatomicaDataPack PACK = AnatomicaDataPack.builtInDefault();
    private static final UUID OWNER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Test
    void evaluatesHealthyOneLegBothLegsAndSuspendedModifiers() {
        EvaluatedBody healthy = BodyEvaluator.evaluate(BodyState.empty(), PACK.schema(), OWNER_ID, Set.of());
        LocomotionDecision healthyDec = LocomotionPolicy.evaluateModifiers(profile(healthy), PACK.model(ModelSections.HOPPING), false);
        assertTrue(healthyDec.movementSpeedMultiplier().isEmpty());
        assertTrue(healthyDec.jumpStrengthMultiplier().isEmpty());
        assertTrue(healthyDec.allowSprint());

        BodyState oneMissingState = BodyState.empty().withPartState(PACK.schema(), CoreIds.LEFT_LEG, CorePartState.MISSING);
        EvaluatedBody oneMissing = BodyEvaluator.evaluate(oneMissingState, PACK.schema(), OWNER_ID, Set.of());
        LocomotionDecision oneDec = LocomotionPolicy.evaluateModifiers(profile(oneMissing), PACK.model(ModelSections.HOPPING), false);
        assertEquals(-0.35, oneDec.movementSpeedMultiplier().orElseThrow(), 1e-6);
        assertTrue(oneDec.jumpStrengthMultiplier().isEmpty());
        assertFalse(oneDec.allowSprint());

        BodyState bothMissingState = oneMissingState.withPartState(PACK.schema(), CoreIds.RIGHT_LEG, CorePartState.MISSING);
        EvaluatedBody bothMissing = BodyEvaluator.evaluate(bothMissingState, PACK.schema(), OWNER_ID, Set.of());
        LocomotionDecision bothDec = LocomotionPolicy.evaluateModifiers(profile(bothMissing), PACK.model(ModelSections.HOPPING), false);
        assertEquals(-0.65, bothDec.movementSpeedMultiplier().orElseThrow(), 1e-6);
        assertEquals(-0.35, bothDec.jumpStrengthMultiplier().orElseThrow(), 1e-6);
        assertFalse(bothDec.allowSprint());

        // Creative/Spectator suspends all deficits
        LocomotionDecision suspended = LocomotionPolicy.evaluateModifiers(profile(bothMissing), PACK.model(ModelSections.HOPPING), true);
        assertTrue(suspended.movementSpeedMultiplier().isEmpty());
        assertTrue(suspended.jumpStrengthMultiplier().isEmpty());
        assertTrue(suspended.allowSprint());

        // Data-driven: a pack whose rules carry no locomotion block leaves movement alone
        LocomotionDecision noRule = LocomotionPolicy.evaluateModifiers(
                io.github.danielosipov.anatomica.core.deficit.DeficitProfile.NONE, PACK.model(ModelSections.HOPPING), false);
        assertTrue(noRule.movementSpeedMultiplier().isEmpty());
        assertTrue(noRule.allowSprint());
    }

    private static io.github.danielosipov.anatomica.core.deficit.DeficitProfile profile(EvaluatedBody body) {
        return io.github.danielosipov.anatomica.core.deficit.DeficitProfile.of(PACK.deficits(), body);
    }

    @Test
    void leglessMobsShrinkFromTheirOwnSize() {
        HitboxConfig hitbox = PACK.model(ModelSections.HITBOX);
        ScaledDimensions zombie = LocomotionPolicy.leglessMobDimensions(hitbox, 0.6F, 1.95F, 1.74F);
        assertEquals(0.6F, zombie.width(), 1e-5F);
        assertEquals(1.21875F, zombie.height(), 1e-5F);
        assertEquals(1.0875F, zombie.eyeHeight(), 1e-5F);

        // The model sinks by what the hitbox loses, so both keep the same top, whatever the size of the mob.
        assertEquals(1.21875F - 1.95F, hitbox.leglessMobModelYOffset(1.95F), 1e-5F);
        assertEquals(-0.9F, hitbox.leglessMobModelYOffset(2.4F), 1e-5F);
    }

    @Test
    void computesPoseClearanceCascadeAndScaledHitboxDimensions() {
        ScaledDimensions standing = LocomotionPolicy.scaledDimensions(PACK.model(ModelSections.HITBOX), "standing", 1.5F);
        assertEquals(0.9F, standing.width(), 1e-5F);
        assertEquals(1.6875F, standing.height(), 1e-5F);
        assertEquals(1.425F, standing.eyeHeight(), 1e-5F);

        ScaledDimensions fallback = LocomotionPolicy.scaledDimensions(PACK.model(ModelSections.HITBOX), "unknown_pose", 1.0F);
        assertEquals(1.125F, fallback.height(), 1e-5F);

        // Standing fits when not crouching -> STANDING
        assertEquals(Optional.of(LocomotionPose.STANDING),
                LocomotionPolicy.selectForcedPose(true, false, false, true, true));

        // 1-block ceiling prevents standing -> falls back to CROUCHING
        assertEquals(Optional.of(LocomotionPose.CROUCHING),
                LocomotionPolicy.selectForcedPose(true, false, false, false, true));

        // Tighter ceiling prevents crouching too -> SWIMMING
        assertEquals(Optional.of(LocomotionPose.SWIMMING),
                LocomotionPolicy.selectForcedPose(true, false, false, false, false));

        // Shift crouch prefers CROUCHING even when standing fits
        assertEquals(Optional.of(LocomotionPose.CROUCHING),
                LocomotionPolicy.selectForcedPose(true, false, true, true, true));

        // Healthy or special pose releases only owned forced pose
        assertEquals(Optional.empty(),
                LocomotionPolicy.selectForcedPose(false, false, false, true, true));
        assertEquals(Optional.empty(),
                LocomotionPolicy.selectForcedPose(true, true, false, true, true));
    }

    @Test
    void computesNormalizedHopImpulseAndRespectsGuards() {
        HopImpulse diag = LocomotionPolicy.hopImpulse(true, false, PACK.model(ModelSections.HOPPING), 3.0, 4.0);
        assertFalse(diag.isZero());
        assertEquals(0.22 * (3.0 / 5.0), diag.x(), 1e-6);
        assertEquals(0.22 * (4.0 / 5.0), diag.z(), 1e-6);

        // Straight up/down look vector yields zero impulse
        assertTrue(LocomotionPolicy.hopImpulse(true, false, PACK.model(ModelSections.HOPPING), 0.001, 0.001).isZero());
        assertTrue(LocomotionPolicy.hopImpulse(false, false, PACK.model(ModelSections.HOPPING), 1.0, 0.0).isZero());
        assertTrue(LocomotionPolicy.hopImpulse(true, true, PACK.model(ModelSections.HOPPING), 1.0, 0.0).isZero());
    }
}
