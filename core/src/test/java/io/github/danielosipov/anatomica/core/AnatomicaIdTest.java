package io.github.danielosipov.anatomica.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AnatomicaIdTest {

    @Test
    void parsesValidIdsAndComparesDeterministically() {
        AnatomicaId a = AnatomicaId.parse("anatomica:left_arm");
        AnatomicaId b = AnatomicaId.of("anatomica", "sub/part_1.v2");

        assertEquals("anatomica", a.namespace());
        assertEquals("left_arm", a.path());
        assertEquals("anatomica:left_arm", a.toString());
        assertEquals("anatomica:sub/part_1.v2", b.toString());
        assertTrue(a.compareTo(b) < 0);
        assertEquals(a, AnatomicaId.of("anatomica", "left_arm"));
    }

    @Test
    void rejectsMalformedIds() {
        assertThrows(IllegalArgumentException.class, () -> AnatomicaId.parse("left_arm"));
        assertThrows(IllegalArgumentException.class, () -> AnatomicaId.parse(":left_arm"));
        assertThrows(IllegalArgumentException.class, () -> AnatomicaId.parse("anatomica:"));
        assertThrows(IllegalArgumentException.class, () -> AnatomicaId.parse("Anatomica:left_arm"));
        assertThrows(IllegalArgumentException.class, () -> AnatomicaId.of("anatomica", "bad path"));
        assertThrows(IllegalArgumentException.class, () -> AnatomicaId.of("ns/bad", "ok"));
    }
}
