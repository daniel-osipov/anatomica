package io.github.danielosipov.anatomica.api.runtime;

/**
 * The two clocks of a body holder.
 */
public enum ClockType {
    /** World game time; advances even while the holder is offline. */
    WORLD_TIME,
    /** The holder's online play time; advances only while the holder is online. */
    PLAY_TIME
}
