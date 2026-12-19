package io.github.danielosipov.anatomica.core.hud;

import java.util.ArrayList;
import java.util.List;

/** Short-lived HUD notifications, oldest first (Spec 13). Not thread-safe. */
public final class NotificationQueue<T> {
    private record Entry<T>(T value, int ticksLeft) {}

    private List<Entry<T>> entries = new ArrayList<>();

    /** Shows {@code value} for {@code ticks}; the oldest entries make room beyond {@code max}. */
    public void add(T value, int ticks, int max) {
        entries.add(new Entry<>(value, ticks));
        while (entries.size() > max) {
            entries.removeFirst();
        }
    }

    public void tick() {
        List<Entry<T>> next = new ArrayList<>();
        for (Entry<T> entry : entries) {
            if (entry.ticksLeft() > 1) {
                next.add(new Entry<>(entry.value(), entry.ticksLeft() - 1));
            }
        }
        entries = next;
    }

    public List<T> entries() {
        return entries.stream().map(Entry::value).toList();
    }

    public void clear() {
        entries.clear();
    }
}
