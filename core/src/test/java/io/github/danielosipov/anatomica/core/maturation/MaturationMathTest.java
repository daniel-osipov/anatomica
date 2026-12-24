package io.github.danielosipov.anatomica.core.maturation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.MaturationRecord;
import io.github.danielosipov.anatomica.core.time.ClockKind;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class MaturationMathTest {
    private static final MaturationDefinition GROWTH =
            new MaturationDefinition(ClockKind.PLAY_TIME, 300L, List.of(100L, 200L, 300L), Optional.empty());

    static BodyClock clock(long world, long play) {
        return new BodyClock() {
            @Override
            public long worldTime() {
                return world;
            }

            @Override
            public long playTime() {
                return play;
            }
        };
    }

    @Test
    void elapsedUsesSelectedClockAndCapsAtDuration() {
        MaturationRecord seeded = MaturationMath.seed(clock(5000L, 50L));
        assertEquals(0L, MaturationMath.elapsed(GROWTH, seeded, clock(5000L, 50L)));
        // world time racing ahead (offline) does not count for a play_time counter
        assertEquals(120L, MaturationMath.elapsed(GROWTH, seeded, clock(999_999L, 170L)));
        assertEquals(300L, MaturationMath.elapsed(GROWTH, seeded, clock(0L, 10_000L)));
        // backward clock (stats reset) never yields negative progress
        assertEquals(0L, MaturationMath.elapsed(GROWTH, seeded, clock(0L, 10L)));
    }

    @Test
    void stagesAndNewlyReachedFireOncePerStage() {
        MaturationRecord seeded = MaturationMath.seed(clock(0L, 0L));
        assertEquals(0, MaturationMath.stage(GROWTH, 99L));
        assertEquals(2, MaturationMath.stage(GROWTH, 250L));
        assertEquals(List.of(1, 2), MaturationMath.newlyReached(GROWTH, seeded, clock(0L, 250L)));
        MaturationRecord marked = MaturationMath.markReached(seeded, 2);
        assertEquals(List.of(), MaturationMath.newlyReached(GROWTH, marked, clock(0L, 260L)));
        assertEquals(List.of(3), MaturationMath.newlyReached(GROWTH, marked, clock(0L, 400L)));
    }

    @Test
    void setAnchorsAtNowAndLowersReachedStage() {
        MaturationRecord progressed = MaturationMath.markReached(MaturationMath.seed(clock(0L, 0L)), 3);
        MaturationRecord set = MaturationMath.set(GROWTH, progressed, 150L, clock(70L, 500L));
        assertEquals(150L, MaturationMath.elapsed(GROWTH, set, clock(70L, 500L)));
        assertEquals(1, set.reachedStage());
        assertEquals(180L, MaturationMath.elapsed(GROWTH, set, clock(70L, 530L)));
        assertEquals(300L, MaturationMath.elapsed(GROWTH, MaturationMath.set(GROWTH, set, 9999L, clock(0L, 0L)), clock(0L, 0L)));
        assertEquals(0L, MaturationMath.elapsed(GROWTH, MaturationMath.reset(clock(1L, 900L)), clock(1L, 900L)));
    }

    @Test
    void definitionRejectsInvalidStages() {
        assertThrows(IllegalArgumentException.class,
                () -> new MaturationDefinition(ClockKind.WORLD_TIME, 0L, List.of(), Optional.empty()));
        assertThrows(IllegalArgumentException.class,
                () -> new MaturationDefinition(ClockKind.WORLD_TIME, 100L, List.of(50L, 40L), Optional.empty()));
        assertThrows(IllegalArgumentException.class,
                () -> new MaturationDefinition(ClockKind.WORLD_TIME, 100L, List.of(150L), Optional.empty()));
    }

    /** {@code reached_stage} comes from saves and item components, so it can be any number. */
    @Test
    void forgedReachedStageReportsOnlyRealStages() {
        MaturationRecord forged = new MaturationRecord(0L, 0L, 0L, -1000);
        assertEquals(List.of(), MaturationMath.newlyReached(GROWTH, forged, clock(0L, 50L)));
        assertEquals(List.of(1, 2), MaturationMath.newlyReached(GROWTH, forged, clock(0L, 250L)));
        MaturationRecord highest = new MaturationRecord(0L, 0L, 0L, Integer.MAX_VALUE);
        assertEquals(List.of(), MaturationMath.newlyReached(GROWTH, highest, clock(0L, 250L)));
    }
}
