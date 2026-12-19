package io.github.danielosipov.anatomica.core.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class IncomingDamageTest {
    private static EffectBlock.IncomingResult result(boolean cancel, Double scale, Double add, Double reflect) {
        return new EffectBlock.IncomingResult(cancel, Optional.ofNullable(scale).map(LevelValue::constant),
                Optional.ofNullable(add).map(LevelValue::constant), Optional.ofNullable(reflect).map(LevelValue::constant));
    }

    @Test
    void addsBeforeScalingAndSumsReflect() {
        IncomingDamage.Outcome out = IncomingDamage.combine(10.0, List.of(
                IncomingDamage.Contribution.of(result(false, 0.5, null, 0.25), 1),
                IncomingDamage.Contribution.of(result(false, null, -2.0, 0.5), 1),
                IncomingDamage.Contribution.of(result(false, 0.5, null, null), 1)));
        assertFalse(out.cancelled());
        assertEquals((10.0 - 2.0) * 0.5 * 0.5, out.amount(), 1e-9);
        assertEquals(0.75, out.reflectFraction(), 1e-9);
        assertEquals(7.5, out.reflectedDamage(), 1e-9, "reflect is a fraction of the damage the attacker dealt");
    }

    @Test
    void cancelWinsButReflectStillApplies() {
        IncomingDamage.Outcome out = IncomingDamage.combine(8.0, List.of(
                IncomingDamage.Contribution.of(result(false, 3.0, 5.0, null), 1),
                IncomingDamage.Contribution.of(result(true, null, null, 0.5), 1)));
        assertTrue(out.cancelled());
        assertEquals(0.0, out.amount());
        assertEquals(4.0, out.reflectedDamage(), 1e-9);
    }

    @Test
    void neverNegativeAndUnchangedWithoutContributions() {
        assertEquals(0.0, IncomingDamage.combine(3.0, List.of(
                IncomingDamage.Contribution.of(result(false, null, -10.0, -1.0), 1))).amount());
        assertEquals(0.0, IncomingDamage.combine(3.0, List.of(
                IncomingDamage.Contribution.of(result(false, null, null, -1.0), 1))).reflectFraction());
        IncomingDamage.Outcome none = IncomingDamage.combine(3.0, List.of());
        assertEquals(3.0, none.amount());
        assertFalse(none.changed());
    }

    @Test
    void levelValuesResolveAtTheCopyCount() {
        EffectBlock.IncomingResult scaled = new EffectBlock.IncomingResult(false,
                Optional.of(new LevelValue.Linear(0.9, -0.1)), Optional.empty(), Optional.empty());
        assertEquals(10.0 * 0.7, IncomingDamage.combine(10.0, List.of(IncomingDamage.Contribution.of(scaled, 3)))
                .amount(), 1e-9);
    }

    @Test
    void aHugeHitStaysFiniteAsAFloat() {
        var doubled = List.of(IncomingDamage.Contribution.scale(2.0));
        assertEquals(Float.MAX_VALUE, (float) IncomingDamage.combine(Float.MAX_VALUE, doubled).amount());
        assertEquals(Float.MAX_VALUE, (float) IncomingDamage.combine(Float.POSITIVE_INFINITY, doubled).amount());
        assertEquals(0.0, IncomingDamage.combine(Float.POSITIVE_INFINITY,
                List.of(IncomingDamage.Contribution.scale(0.0))).amount(), "not NaN");
    }
}
