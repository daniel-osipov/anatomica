package io.github.danielosipov.anatomica.core.ability;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.HeldAbilities.Held;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HeldAbilitiesTest {
    private static final AnatomicaId HOOK = AnatomicaId.of("ex", "hook");
    private static final AnatomicaId LEAP = AnatomicaId.of("ex", "leap");
    private static final UUID LEFT = new UUID(0L, 1L);
    private static final UUID RIGHT = new UUID(0L, 2L);

    private final HeldAbilities held = new HeldAbilities();

    @Test
    void everyPressIsReleasedOnce() {
        Held left = new Held(LEFT, HOOK, false);
        held.press(left);
        assertEquals(List.of(), held.release(HOOK, Optional.of(RIGHT)), "Another instance");
        assertEquals(List.of(), held.release(LEAP, Optional.of(LEFT)), "Another ability");
        assertEquals(List.of(left), held.release(HOOK, Optional.of(LEFT)));
        assertEquals(List.of(), held.release(HOOK, Optional.of(LEFT)), "Already released");
    }

    @Test
    void aKeyReleasesWhatItPressedWhicheverInstanceThatWas() {
        Held byHotkey = new Held(LEFT, HOOK, false);
        Held byKey = new Held(RIGHT, HOOK, true);
        held.press(byHotkey);
        held.press(byKey);
        assertEquals(List.of(byKey), held.release(HOOK, Optional.empty()));
        assertEquals(List.of(byHotkey), held.release(HOOK, Optional.of(LEFT)));
    }

    @Test
    void whatCannotBeHeldAnyLongerIsReleased() {
        Held left = new Held(LEFT, HOOK, false);
        Held right = new Held(RIGHT, LEAP, true);
        held.press(left);
        held.press(right);
        assertEquals(List.of(right), held.releaseUnless(h -> h.instanceId().equals(LEFT)));
        assertEquals(List.of(left), held.releaseUnless(h -> false));
        assertEquals(List.of(), held.releaseUnless(h -> false));
    }
}
