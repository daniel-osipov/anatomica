package io.github.danielosipov.anatomica.core.ability;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class HotkeyMatcherTest {
    private static List<Hotkey> match(String pressed, String... assigned) {
        return HotkeyMatcher.match(Hotkey.parse(pressed), java.util.Arrays.stream(assigned).map(Hotkey::parse).toList(),
                Function.identity());
    }

    @Test
    void theExactCombinationWins() {
        assertEquals(List.of(Hotkey.parse("ctrl+g")), match("ctrl+g", "g", "ctrl+g", "ctrl+shift+g"));
        assertEquals(List.of(Hotkey.parse("g")), match("g", "g", "ctrl+g"));
    }

    @Test
    void aPlainHotkeyAlsoWorksWithModifiersHeld() {
        assertEquals(List.of(Hotkey.parse("g")), match("shift+g", "g", "ctrl+g"), "sneaking must not block hotkeys");
        assertEquals(List.of(), match("shift+g", "ctrl+g"));
        assertEquals(List.of(), match("g", "ctrl+g"));
    }

    @Test
    void oneKeyMayTriggerSeveralAbilities() {
        assertEquals(2, match("g", "g", "g").size());
    }

    @Test
    void mouseAndKeyboardCodesNeverMix() {
        assertEquals(List.of(), HotkeyMatcher.match(Hotkey.mouse(4), List.of(Hotkey.key(52)), Function.identity()));
    }
}
