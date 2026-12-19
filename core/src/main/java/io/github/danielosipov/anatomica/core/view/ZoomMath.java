package io.github.danielosipov.anatomica.core.view;

/** Pure math of {@code anatomica:zoom} (Spec 8.1); the client applies it. */
public final class ZoomMath {
    /** Vanilla turns the camera by the cube of {@code option * SLOPE + BASE} ({@code MouseHandler.turnPlayer}). */
    private static final double SLOPE = 0.6;
    private static final double BASE = 0.2;

    private ZoomMath() {}

    /** The sensitivity option at which the camera turns {@code scale} times as fast as at {@code option}. */
    public static double sensitivity(double option, double scale) {
        return ((option * SLOPE + BASE) * Math.cbrt(scale) - BASE) / SLOPE;
    }

    /** The zoom level {@code delta} steps from {@code level}, stopping at both ends. */
    public static int step(int level, int count, int delta) {
        return Math.max(0, Math.min(count - 1, level + delta));
    }

    /** A FOV factor moving from one positive value to another over some ticks, at a constant rate of magnification. */
    public record Transition(double from, double to, int elapsed, int ticks) {
        /** Resting at {@code value}. */
        public static Transition at(double value) {
            return new Transition(value, value, 0, 0);
        }

        /** Moves on from the current value to {@code target}. */
        public Transition towards(double target, int overTicks) {
            return new Transition(value(0.0), target, 0, overTicks);
        }

        public Transition tick() {
            return done() ? this : new Transition(from, to, elapsed + 1, ticks);
        }

        public boolean done() {
            return elapsed >= ticks;
        }

        /** The factor {@code partialTick} of a tick from now. */
        public double value(double partialTick) {
            double progress = done() ? 1.0 : Math.min(1.0, (elapsed + partialTick) / ticks);
            return from * Math.pow(to / from, progress);
        }
    }
}
