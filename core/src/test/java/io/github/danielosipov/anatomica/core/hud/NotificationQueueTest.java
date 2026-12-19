package io.github.danielosipov.anatomica.core.hud;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class NotificationQueueTest {
    @Test
    void entriesExpireIndependentlyOldestFirst() {
        NotificationQueue<String> queue = new NotificationQueue<>();
        queue.add("a", 2, 5);
        queue.tick();
        queue.add("b", 2, 5);
        assertEquals(List.of("a", "b"), queue.entries());
        queue.tick();
        assertEquals(List.of("b"), queue.entries());
        queue.tick();
        assertEquals(List.of(), queue.entries());
    }

    @Test
    void theOldestMakesRoom() {
        NotificationQueue<String> queue = new NotificationQueue<>();
        queue.add("a", 10, 2);
        queue.add("b", 10, 2);
        queue.add("c", 10, 2);
        assertEquals(List.of("b", "c"), queue.entries());
        queue.clear();
        assertEquals(List.of(), queue.entries());
    }
}
