package io.github.danielosipov.anatomica.core.time;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.danielosipov.anatomica.core.body.BodyClock;
import org.junit.jupiter.api.Test;

class ClockKindTest {
    private static final BodyClock CLOCK = new BodyClock() {
        @Override
        public long worldTime() {
            return 1000L;
        }

        @Override
        public long playTime() {
            return 40L;
        }
    };

    @Test
    void readsSelectedClockAndParsesWireNames() {
        assertEquals(1000L, ClockKind.WORLD_TIME.read(CLOCK));
        assertEquals(40L, ClockKind.PLAY_TIME.read(CLOCK));
        assertEquals(ClockKind.PLAY_TIME, ClockKind.fromWire("play_time"));
        assertEquals("world_time", ClockKind.WORLD_TIME.wireName());
        assertThrows(IllegalArgumentException.class, () -> ClockKind.fromWire("real_time"));
    }

    @Test
    void elapsedNeverRunsBackwards() {
        assertEquals(600L, ClockKind.elapsed(400L, 1000L));
        assertEquals(0L, ClockKind.elapsed(1000L, 400L));
    }
}
