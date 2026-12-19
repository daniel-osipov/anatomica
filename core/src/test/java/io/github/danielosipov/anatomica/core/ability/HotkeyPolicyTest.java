package io.github.danielosipov.anatomica.core.ability;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class HotkeyPolicyTest {
    private static final List<HotkeyPolicy.Mapping> MAPPINGS = List.of(
            new HotkeyPolicy.Mapping("forward", Hotkey.parse("w"), true),
            new HotkeyPolicy.Mapping("inventory", Hotkey.parse("e"), false),
            new HotkeyPolicy.Mapping("other_mod", Hotkey.parse("ctrl+k"), false));

    private static HotkeyPolicy.Check check(String wanted) {
        return HotkeyPolicy.check(Hotkey.parse(wanted), MAPPINGS);
    }

    @Test
    void freeKeysAreAccepted() {
        assertEquals(HotkeyPolicy.Check.OK, check("g"));
        assertEquals(HotkeyPolicy.Check.OK, check("mouse5"));
    }

    @Test
    void aBoundKeyNeedsAModifier() {
        assertEquals(new HotkeyPolicy.Check(HotkeyPolicy.Verdict.NEEDS_MODIFIER, Optional.of("inventory")), check("e"));
        assertEquals(HotkeyPolicy.Check.OK, check("ctrl+e"));
        assertEquals(new HotkeyPolicy.Check(HotkeyPolicy.Verdict.NEEDS_MODIFIER, Optional.of("other_mod")), check("k"),
                "a plain hotkey also fires with modifiers held");
    }

    @Test
    void anExactCombinationOfAnotherMappingIsTaken() {
        assertEquals(new HotkeyPolicy.Check(HotkeyPolicy.Verdict.TAKEN, Optional.of("other_mod")), check("ctrl+k"));
        assertEquals(HotkeyPolicy.Check.OK, check("alt+k"));
    }

    @Test
    void reservedKeysAreNeverAccepted() {
        assertEquals(new HotkeyPolicy.Check(HotkeyPolicy.Verdict.RESERVED, Optional.of("forward")), check("w"));
        assertEquals(new HotkeyPolicy.Check(HotkeyPolicy.Verdict.RESERVED, Optional.of("forward")), check("shift+w"),
                "sneaking forward must not assign shift+w");
    }
}
