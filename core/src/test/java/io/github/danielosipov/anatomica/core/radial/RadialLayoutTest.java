package io.github.danielosipov.anatomica.core.radial;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class RadialLayoutTest {
    @Test
    void groupsStayTogetherAndLongOnesAreSplit() {
        assertEquals(List.of(List.of("a1", "a2", "b1"), List.of("c1", "c2")),
                RadialLayout.pages(List.of(List.of("a1", "a2"), List.of("b1"), List.of("c1", "c2")), 4));
        assertEquals(List.of(List.of("a1"), List.of("b1", "b2", "b3"), List.of("b4", "c1")),
                RadialLayout.pages(List.of(List.of("a1"), List.of("b1", "b2", "b3", "b4"), List.of("c1")), 3));
        assertEquals(List.of(), RadialLayout.pages(List.of(), 4));
    }

    @Test
    void pagesWrapAround() {
        assertEquals(0, RadialLayout.turn(2, 3, 1));
        assertEquals(2, RadialLayout.turn(0, 3, -1));
        assertEquals(0, RadialLayout.turn(5, 0, 1));
    }

    @Test
    void theFirstSectorIsOnTopAndTheyRunClockwise() {
        assertEquals(0, RadialLayout.sector(0, -50, 4, 10));
        assertEquals(1, RadialLayout.sector(50, 0, 4, 10));
        assertEquals(2, RadialLayout.sector(0, 50, 4, 10));
        assertEquals(3, RadialLayout.sector(-50, 0, 4, 10));
        assertEquals(0, RadialLayout.sector(-34, -36, 4, 10), "a sector reaches halfway to its neighbours");
        assertEquals(0, RadialLayout.sector(0, 50, 1, 10));
        for (int i = 0; i < 7; i++) {
            double angle = RadialLayout.angle(i, 7);
            assertEquals(i, RadialLayout.sector(Math.cos(angle) * 60, Math.sin(angle) * 60, 7, 10));
        }
    }

    @Test
    void theCentreAndAnEmptyPageSelectNothing() {
        assertEquals(RadialLayout.NONE, RadialLayout.sector(3, 4, 4, 10));
        assertEquals(RadialLayout.NONE, RadialLayout.sector(50, 0, 0, 10));
    }
}
