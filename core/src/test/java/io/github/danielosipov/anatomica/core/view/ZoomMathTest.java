package io.github.danielosipov.anatomica.core.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ZoomMathTest {
    private static final double EPS = 1.0e-9;

    /** How far Vanilla turns the camera for one pixel: {@code MouseHandler.turnPlayer}. */
    private static double vanillaTurn(double sensitivity) {
        double d = sensitivity * 0.6 + 0.2;
        return d * d * d * 8.0;
    }

    @Test
    void sensitivityScalesTheActualTurnSpeed() {
        for (double option : new double[] {0.0, 0.25, 0.5, 1.0}) {
            for (double scale : new double[] {1.0, 0.5, 0.1}) {
                assertEquals(vanillaTurn(option) * scale, vanillaTurn(ZoomMath.sensitivity(option, scale)), EPS);
            }
        }
    }

    @Test
    void levelsStopAtBothEnds() {
        assertEquals(1, ZoomMath.step(0, 3, 1));
        assertEquals(2, ZoomMath.step(2, 3, 1));
        assertEquals(0, ZoomMath.step(0, 3, -1));
    }

    @Test
    void aTransitionMovesMonotonicallyToItsTarget() {
        ZoomMath.Transition t = ZoomMath.Transition.at(1.0).towards(0.1, 4);
        double last = t.value(0.0);
        assertEquals(1.0, last, EPS);
        for (int i = 0; i < 4; i++) {
            assertEquals(t.value(1.0), t.tick().value(0.0), EPS, "no jump between ticks");
            t = t.tick();
            assertTrue(t.value(0.0) < last);
            last = t.value(0.0);
        }
        assertEquals(0.1, last, EPS);
        assertTrue(t.done());
        assertEquals(0.1, t.tick().value(1.0), EPS, "stays at the target");
    }

    @Test
    void aTransitionCanTurnBackHalfwayAndBeInstant() {
        ZoomMath.Transition half = ZoomMath.Transition.at(1.0).towards(0.25, 4).tick().tick();
        double now = half.value(0.0);
        ZoomMath.Transition back = half.towards(1.0, 4);
        assertEquals(now, back.value(0.0), EPS);
        assertEquals(0.5, half.towards(0.5, 0).value(0.0), EPS);
    }
}
