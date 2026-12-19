package io.github.danielosipov.anatomica.core.ability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HotkeyTest {
    @Test
    void namesRoundTripInOneCanonicalOrder() {
        Hotkey combo = new Hotkey(Hotkey.Device.KEYBOARD, 71, true, true, true);
        assertEquals("ctrl+alt+shift+g", combo.toString());
        assertEquals(combo, Hotkey.parse("Shift+CTRL+alt+G"));
        assertEquals(Hotkey.key(290), Hotkey.parse("f1"));
        assertEquals(Hotkey.key(320), Hotkey.parse("kp_0"));
        assertEquals(Hotkey.mouse(0), Hotkey.parse("mouse1"));
        assertEquals(Hotkey.mouse(7), Hotkey.parse("mouse8"));
        assertEquals(Hotkey.key(48), Hotkey.parse("0"));
    }

    @Test
    void everyAllowedCodeHasAName() {
        for (int code = Hotkey.MIN_KEY; code <= Hotkey.MAX_KEY; code++) {
            if (!Hotkey.isModifierKey(code)) {
                assertEquals(Hotkey.key(code), Hotkey.parse(Hotkey.key(code).toString()), "code " + code);
            }
        }
        for (int button = 0; button <= Hotkey.MAX_MOUSE; button++) {
            assertEquals(Hotkey.mouse(button), Hotkey.parse(Hotkey.mouse(button).toString()));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "+", "g+", "+g", "ctrl", "ctrl+ctrl+g", "g+ctrl", "nope", "mouse0", "mouse9", "mouse",
            "key_31", "key_349", "key_340", "key_x", "key_99999999999", "ctrl+g+h", "f26", "f0"})
    void malformedNamesAreRejected(String raw) {
        assertThrows(IllegalArgumentException.class, () -> Hotkey.parse(raw));
        assertEquals(Optional.empty(), Hotkey.tryParse(raw));
    }

    @Test
    void codesOutOfRangeAndLoneModifiersAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> Hotkey.key(-1));
        assertThrows(IllegalArgumentException.class, () -> Hotkey.key(349));
        assertThrows(IllegalArgumentException.class, () -> Hotkey.key(340), "left shift is only a modifier");
        assertThrows(IllegalArgumentException.class, () -> Hotkey.mouse(8));
        assertTrue(Hotkey.isModifierKey(347));
    }
}
