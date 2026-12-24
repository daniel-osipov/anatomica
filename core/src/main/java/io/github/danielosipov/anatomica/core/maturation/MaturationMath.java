package io.github.danielosipov.anatomica.core.maturation;

import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.MaturationRecord;
import io.github.danielosipov.anatomica.core.time.ClockKind;
import java.util.ArrayList;
import java.util.List;

/**
 * Lazy maturation math. A {@link MaturationRecord} stores progress banked before the current segment
 * ({@code elapsed_ticks}) and the segment's anchor in both clocks ({@code started_*}).
 */
public final class MaturationMath {
    private MaturationMath() {}

    /** A fresh counter anchored at now. */
    public static MaturationRecord seed(BodyClock clock) {
        return new MaturationRecord(clock.worldTime(), clock.playTime(), 0L, 0);
    }

    /** The stored counter record, or one anchored at installation when the counter was never written. */
    public static MaturationRecord recordOf(ImplantInstanceRecord instance, String counter) {
        MaturationRecord stored = instance.maturation().get(counter);
        return stored != null ? stored
                : new MaturationRecord(instance.installedWorldTime(), instance.installedPlayTime(), 0L, 0);
    }

    public static MaturationRecord reset(BodyClock clock) {
        return seed(clock);
    }

    /** Elapsed ticks, capped at the definition's duration. */
    public static long elapsed(MaturationDefinition def, MaturationRecord record, BodyClock clock) {
        long anchor = def.clock().pick(record.startedWorldTime(), record.startedPlayTime());
        long segment = ClockKind.elapsed(anchor, def.clock().read(clock));
        return Math.min(def.duration(), saturatedAdd(record.elapsedTicks(), segment));
    }

    /** Number of stages reached at {@code elapsed} ticks. */
    public static int stage(MaturationDefinition def, long elapsed) {
        int reached = 0;
        for (long threshold : def.stages()) {
            if (elapsed >= threshold) {
                reached++;
            }
        }
        return reached;
    }

    /** Stages reached since {@link MaturationRecord#reachedStage()} (any number, item data can set it), ascending. */
    public static List<Integer> newlyReached(MaturationDefinition def, MaturationRecord record, BodyClock clock) {
        int current = stage(def, elapsed(def, record, clock));
        List<Integer> out = new ArrayList<>();
        for (int s = 1; s <= current; s++) {
            if (s > record.reachedStage()) {
                out.add(s);
            }
        }
        return out;
    }

    public static MaturationRecord markReached(MaturationRecord record, int stage) {
        return new MaturationRecord(record.startedWorldTime(), record.startedPlayTime(), record.elapsedTicks(),
                Math.max(record.reachedStage(), stage));
    }

    /**
     * Sets progress to {@code value} ticks (clamped to {@code [0, duration]}), anchored at now. The reached stage is
     * lowered if needed so stage events fire again when the counter re-reaches them.
     */
    public static MaturationRecord set(MaturationDefinition def, MaturationRecord record, long value, BodyClock clock) {
        long clamped = Math.max(0L, Math.min(def.duration(), value));
        int reached = Math.min(record.reachedStage(), stage(def, clamped));
        return new MaturationRecord(clock.worldTime(), clock.playTime(), clamped, reached);
    }

    private static long saturatedAdd(long a, long b) {
        long r = a + b;
        return ((a ^ r) & (b ^ r)) < 0 ? Long.MAX_VALUE : r;
    }
}
