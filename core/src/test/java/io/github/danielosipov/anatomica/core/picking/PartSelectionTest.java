package io.github.danielosipov.anatomica.core.picking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PartSelectionTest {
    private static final AnatomicaId EYE = AnatomicaId.parse("anatomica:left_eye");
    private static final AnatomicaId EAR = AnatomicaId.parse("anatomica:left_ear");
    private static final AnatomicaId ARM = AnatomicaId.parse("anatomica:left_arm");

    @Test
    void plainClickReplacesTogglesAndClearsOnEmptySpace() {
        PartSelection selection = new PartSelection(PartSelection.Mode.SINGLE);
        assertTrue(selection.click(Optional.of(EYE), false));
        assertEquals(Set.of(EYE), selection.selected());
        assertTrue(selection.click(Optional.of(EAR), false));
        assertEquals(Set.of(EAR), selection.selected());
        assertTrue(selection.click(Optional.of(EAR), false), "A second click on the selected part deselects it");
        assertEquals(Set.of(), selection.selected());
        selection.click(Optional.of(ARM), false);
        assertTrue(selection.click(Optional.empty(), false));
        assertEquals(Set.of(), selection.selected());
        assertFalse(selection.click(Optional.empty(), false), "Nothing changed");
    }

    @Test
    void shiftAddsAndRemovesOnlyInMultipleMode() {
        PartSelection multi = new PartSelection(PartSelection.Mode.MULTIPLE);
        multi.click(Optional.of(EYE), false);
        multi.click(Optional.of(EAR), true);
        multi.click(Optional.of(ARM), true);
        assertEquals(List.of(EYE, EAR, ARM), List.copyOf(multi.selected()));
        multi.click(Optional.of(EAR), true);
        assertEquals(List.of(EYE, ARM), List.copyOf(multi.selected()));
        multi.click(Optional.of(EYE), false);
        assertEquals(List.of(ARM), List.copyOf(multi.selected()), "A plain click on a selected part also only deselects it");
        assertFalse(multi.click(Optional.empty(), true), "Shift+click on empty space keeps the selection");
        multi.click(Optional.of(EYE), false);
        assertEquals(Set.of(EYE), multi.selected(), "A plain click on an unselected part replaces the selection");

        PartSelection single = new PartSelection(PartSelection.Mode.SINGLE);
        single.click(Optional.of(EYE), false);
        single.click(Optional.of(EAR), true);
        assertEquals(Set.of(EAR), single.selected(), "Shift does not add in SINGLE mode");
    }

    @Test
    void setAndModeChangesRespectTheMode() {
        PartSelection selection = new PartSelection(PartSelection.Mode.MULTIPLE);
        assertTrue(selection.set(List.of(EYE, EAR)));
        assertFalse(selection.set(List.of(EYE, EAR)));
        assertTrue(selection.setMode(PartSelection.Mode.SINGLE));
        assertEquals(Set.of(EAR), selection.selected(), "Switching to SINGLE keeps the most recent part");
        assertThrows(IllegalArgumentException.class, () -> selection.set(List.of(EYE, ARM)));
        assertEquals(PartSelection.Mode.SINGLE, selection.mode());
    }
}
