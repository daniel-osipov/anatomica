package io.github.danielosipov.anatomica.core.body;

/**
 * Injected clocks for a body holder (Spec 6.1): world game time and the holder's online play time.
 */
public interface BodyClock {
    long worldTime();

    long playTime();

    /** A clock that always reads the given times (tests, commands, frozen corpse {@code play_time}). */
    static BodyClock fixed(long worldTime, long playTime) {
        return new BodyClock() {
            @Override
            public long worldTime() {
                return worldTime;
            }

            @Override
            public long playTime() {
                return playTime;
            }
        };
    }
}
