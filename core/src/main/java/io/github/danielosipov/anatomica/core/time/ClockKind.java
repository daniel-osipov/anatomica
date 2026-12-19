package io.github.danielosipov.anatomica.core.time;

import io.github.danielosipov.anatomica.core.body.BodyClock;
import java.util.Objects;

/**
 * The two clocks of Spec 6.1: {@code world_time} advances even while the holder is offline, {@code play_time}
 * only while the holder is online.
 */
public enum ClockKind {
    WORLD_TIME("world_time"),
    PLAY_TIME("play_time");

    private final String wireName;

    ClockKind(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    public long read(BodyClock clock) {
        Objects.requireNonNull(clock, "clock");
        return this == WORLD_TIME ? clock.worldTime() : clock.playTime();
    }

    /** The anchor of this clock among a pair of timestamps recorded in both clocks. */
    public long pick(long worldTime, long playTime) {
        return this == WORLD_TIME ? worldTime : playTime;
    }

    public static ClockKind fromWire(String wire) {
        for (ClockKind kind : values()) {
            if (kind.wireName.equals(wire)) {
                return kind;
            }
        }
        throw new IllegalArgumentException("Unknown clock '" + wire + "' (expected world_time or play_time)");
    }

    /** Ticks from {@code anchor} to {@code now}; never negative, so a clock running backwards adds no progress. */
    public static long elapsed(long anchor, long now) {
        return Math.max(0L, now - anchor);
    }
}
