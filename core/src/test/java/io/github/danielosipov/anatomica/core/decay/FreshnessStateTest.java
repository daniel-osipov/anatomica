package io.github.danielosipov.anatomica.core.decay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FreshnessStateTest {

    @Test
    void decaysLazilyAndClampsAtZero() {
        FreshnessState f = FreshnessState.fresh(100L, 1_000L, false);
        assertEquals(100L, f.remainingAt(1_000L));
        assertEquals(40L, f.remainingAt(1_060L));
        assertFalse(f.isSpoiledAt(1_099L));
        assertTrue(f.isSpoiledAt(1_100L));
        assertEquals(0L, f.remainingAt(50_000L));
    }

    @Test
    void checkpointFoldsElapsedDecayBeforeChangingRate() {
        FreshnessState cooled = FreshnessState.fresh(100L, 0L, false).checkpoint(0.0, 30L);
        assertEquals(70L, cooled.remainingTicks());
        assertEquals(30L, cooled.lastUpdated());
        assertEquals(70L, cooled.remainingAt(1_000_000L), "rate 0 pauses decay");

        FreshnessState slow = cooled.checkpoint(0.1, 1_000_000L);
        assertEquals(60L, slow.remainingAt(1_000_100L), "rate 0.1 is ten times slower");
    }

    @Test
    void checkpointKeepsWhetherASpoiledItemStaysItself() {
        assertTrue(FreshnessState.fresh(100L, 0L, true).checkpoint(0.5, 30L).staySpoiled());
        assertFalse(FreshnessState.fresh(100L, 0L, false).checkpoint(0.5, 30L).staySpoiled());
    }

    @Test
    void clockGoingBackwardsNeverAddsFreshness() {
        FreshnessState f = FreshnessState.fresh(100L, 1_000L, false);
        assertEquals(100L, f.remainingAt(10L));
        FreshnessState rebased = f.checkpoint(1.0, 10L);
        assertEquals(100L, rebased.remainingTicks());
        assertEquals(90L, rebased.remainingAt(20L));
    }

    @Test
    void rejectsInvalidRatesAndNegativeRemaining() {
        FreshnessState f = FreshnessState.fresh(10L, 0L, false);
        assertThrows(IllegalArgumentException.class, () -> f.checkpoint(-0.5, 1L));
        assertThrows(IllegalArgumentException.class, () -> f.checkpoint(Double.NaN, 1L));
        assertThrows(IllegalArgumentException.class, () -> f.checkpoint(Double.POSITIVE_INFINITY, 1L));
        assertThrows(IllegalArgumentException.class, () -> new FreshnessState(-1L, 1.0, 0L, false));
    }

    @Test
    void largeRatesAndSpansDoNotOverflow() {
        FreshnessState f = new FreshnessState(Long.MAX_VALUE, 1_000.0, 0L, true);
        assertEquals(0L, f.remainingAt(Long.MAX_VALUE));
        assertTrue(f.staySpoiled());
    }
}
