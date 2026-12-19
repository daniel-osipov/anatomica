package io.github.danielosipov.anatomica.core.deficit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GraceTimersTest {
    static final AnatomicaId HEART = AnatomicaId.of("anatomica", "no_circulation");
    static final AnatomicaId LUNGS = AnatomicaId.of("anatomica", "no_respiration");
    static final long DEFAULT = 200L;

    @Test
    void startsCountsDownExpiresAndRetriesAtZero() {
        GraceTimers.Tick start = GraceTimers.tick(Map.of(), Map.of(HEART, OptionalLong.empty(),
                LUNGS, OptionalLong.of(3)), DEFAULT, false);
        assertEquals(Map.of(HEART, 200, LUNGS, 3), start.timers(), "independent timers start at full length");
        assertTrue(start.changed(), "starting a timer needs an owner sync");
        assertTrue(start.expired().isEmpty());

        GraceTimers.Tick t = start;
        for (int i = 0; i < 3; i++) {
            t = GraceTimers.tick(t.timers(), Map.of(HEART, OptionalLong.empty(), LUNGS, OptionalLong.of(3)), DEFAULT, false);
            assertFalse(t.changed(), "a countdown step is not synced");
        }
        assertEquals(Map.of(HEART, 197, LUNGS, 0), t.timers());
        assertTrue(t.expired().isEmpty(), "reaching 0 is not yet expiry");

        GraceTimers.Tick dying = GraceTimers.tick(t.timers(), Map.of(HEART, OptionalLong.empty(), LUNGS, OptionalLong.of(3)),
                DEFAULT, false);
        assertEquals(Set.of(LUNGS), dying.expired());
        assertEquals(0, dying.timers().get(LUNGS), "stays at 0 and retries until death lands");
        assertEquals(Set.of(LUNGS), GraceTimers.tick(dying.timers(),
                Map.of(HEART, OptionalLong.empty(), LUNGS, OptionalLong.of(3)), DEFAULT, false).expired());
    }

    @Test
    void theClientCountsEveryTimerDownAndStopsAtZero() {
        assertEquals(Map.of(HEART, 199, LUNGS, 0), GraceTimers.countDown(Map.of(HEART, 200, LUNGS, 1)));
        assertEquals(Map.of(LUNGS, 0), GraceTimers.countDown(Map.of(LUNGS, 0)), "only the server lets the holder die");
    }

    @Test
    void suspendedFreezesAndInactiveRulesAreRemoved() {
        Map<AnatomicaId, Integer> timers = Map.of(HEART, 50, LUNGS, 0);
        GraceTimers.Tick frozen = GraceTimers.tick(timers, Map.of(HEART, OptionalLong.empty(), LUNGS, OptionalLong.empty()),
                DEFAULT, true);
        assertEquals(timers, frozen.timers());
        assertTrue(frozen.expired().isEmpty(), "Creative/Spectator never expires");
        assertFalse(frozen.changed());

        GraceTimers.Tick healed = GraceTimers.tick(timers, Map.of(LUNGS, OptionalLong.empty()), DEFAULT, true);
        assertEquals(Map.of(LUNGS, 0), healed.timers(), "a restored function removes its timer");
        assertTrue(healed.changed());

        GraceTimers.Tick none = GraceTimers.tick(Map.of(), Map.of(), DEFAULT, false);
        assertTrue(none.timers().isEmpty());
        assertFalse(none.changed());
    }

    @Test
    void resetRestartsAtFullLength() {
        Map<AnatomicaId, OptionalLong> lethal = Map.of(HEART, OptionalLong.empty(), LUNGS, OptionalLong.of(30));
        assertEquals(Map.of(HEART, 200, LUNGS, 30), GraceTimers.resetAll(Map.of(HEART, 0, LUNGS, 2), lethal, DEFAULT));
        assertEquals(Map.of(HEART, 3), GraceTimers.resetAll(Map.of(HEART, 3), Map.of(), DEFAULT),
                "timers of rules that are not lethal any more are left to the next tick");
    }
}
