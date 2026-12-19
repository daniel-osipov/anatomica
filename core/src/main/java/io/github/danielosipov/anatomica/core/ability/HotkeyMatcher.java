package io.github.danielosipov.anatomica.core.ability;

import java.util.Collection;
import java.util.List;
import java.util.function.Function;

/** Finds what a pressed key triggers (Spec 8.3). */
public final class HotkeyMatcher {
    private HotkeyMatcher() {}

    /**
     * Everything assigned to exactly {@code pressed}. If there is nothing, everything assigned to the key without
     * modifiers, so hotkeys keep working while the player sneaks or sprints.
     */
    public static <T> List<T> match(Hotkey pressed, Collection<T> assigned, Function<T, Hotkey> hotkeyOf) {
        List<T> exact = assigned.stream().filter(a -> hotkeyOf.apply(a).equals(pressed)).toList();
        if (!exact.isEmpty()) {
            return exact;
        }
        return assigned.stream().filter(a -> !hotkeyOf.apply(a).hasModifiers() && hotkeyOf.apply(a).sameKey(pressed))
                .toList();
    }
}
