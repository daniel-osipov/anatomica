package io.github.danielosipov.anatomica.core.hud;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Stacks HUD elements in one box (Spec 13). */
public final class HudLayout {
    private HudLayout() {}

    /** An element and its size in GUI pixels; lighter elements come first. */
    public record Item(String id, int width, int height, int weight) {}

    /** An element's top edge inside the box. */
    public record Placed(String id, int y, int height) {}

    /** The box around all placed elements, padding included; 0 by 0 without any. */
    public record Box(int width, int height, List<Placed> placed) {
        public Box {
            placed = List.copyOf(placed);
        }
    }

    /**
     * Orders {@code items} by weight, then ID, {@code gap} pixels apart. Elements without a height take no space; one
     * that would make the box higher than {@code maxHeight} is left out.
     */
    public static Box stack(List<Item> items, int maxHeight, int padding, int gap) {
        List<Item> sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparingInt(Item::weight).thenComparing(Item::id));
        List<Placed> placed = new ArrayList<>();
        int width = 0;
        int bottom = padding;
        for (Item item : sorted) {
            int y = placed.isEmpty() ? padding : bottom + gap;
            if (item.height() <= 0 || y + item.height() + padding > maxHeight) {
                continue;
            }
            placed.add(new Placed(item.id(), y, item.height()));
            bottom = y + item.height();
            width = Math.max(width, item.width());
        }
        return placed.isEmpty() ? new Box(0, 0, List.of())
                : new Box(width + 2 * padding, bottom + padding, placed);
    }
}
