package io.github.danielosipov.anatomica.core.hud;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class HudLayoutTest {
    private static HudLayout.Item item(String id, int width, int height, int weight) {
        return new HudLayout.Item(id, width, height, weight);
    }

    @Test
    void stacksByWeightThenIdWithGaps() {
        HudLayout.Box box = HudLayout.stack(List.of(item("b", 40, 10, 5), item("c", 60, 20, 0), item("a", 10, 10, 5)),
                200, 3, 2);
        assertEquals(new HudLayout.Box(66, 50, List.of(new HudLayout.Placed("c", 3, 20), new HudLayout.Placed("a", 25, 10),
                new HudLayout.Placed("b", 37, 10))), box);
    }

    @Test
    void whatDoesNotFitOnTheScreenIsLeftOut() {
        HudLayout.Box box = HudLayout.stack(List.of(item("a", 10, 10, 0), item("huge", 10, 500, 1), item("b", 10, 10, 2)),
                40, 3, 2);
        assertEquals(List.of("a", "b"), box.placed().stream().map(HudLayout.Placed::id).toList());
    }

    @Test
    void emptyElementsTakeNoSpace() {
        assertEquals(new HudLayout.Box(0, 0, List.of()), HudLayout.stack(List.of(item("a", 10, 0, 0)), 100, 3, 2));
        assertEquals(new HudLayout.Box(0, 0, List.of()), HudLayout.stack(List.of(), 100, 3, 2));
    }
}
