package io.github.danielosipov.anatomica.core.picking;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.SequencedSet;

/**
 * Click-to-select rules of the body GUI (Spike 10): clicking a selected part deselects it; a plain click on another
 * part replaces the selection; Shift+click adds it in {@link Mode#MULTIPLE}; a plain click on empty space clears.
 * Iteration order is selection order.
 */
public final class PartSelection {
    /** Whether Shift+click may build a selection of several parts. */
    public enum Mode { SINGLE, MULTIPLE }

    private Mode mode;
    private final SequencedSet<AnatomicaId> selected = new LinkedHashSet<>();

    public PartSelection(Mode mode) {
        this.mode = Objects.requireNonNull(mode, "mode");
    }

    public Mode mode() {
        return mode;
    }

    /** @return whether the selection changed */
    public boolean setMode(Mode newMode) {
        mode = Objects.requireNonNull(newMode, "mode");
        if (mode == Mode.SINGLE && selected.size() > 1) {
            AnatomicaId last = selected.getLast();
            selected.clear();
            selected.add(last);
            return true;
        }
        return false;
    }

    /**
     * Applies one click.
     *
     * @param hit the part under the cursor, or empty for empty space
     * @param shift whether Shift was held
     * @return whether the selection changed
     */
    public boolean click(Optional<AnatomicaId> hit, boolean shift) {
        boolean adding = shift && mode == Mode.MULTIPLE;
        if (hit.isEmpty()) {
            if (adding || selected.isEmpty()) {
                return false;
            }
            selected.clear();
            return true;
        }
        if (selected.remove(hit.get())) {
            return true;
        }
        if (!adding) {
            selected.clear();
        }
        selected.add(hit.get());
        return true;
    }

    /**
     * Replaces the selection.
     *
     * @return whether the selection changed
     * @throws IllegalArgumentException if more than one part is given in {@link Mode#SINGLE}
     */
    public boolean set(Collection<AnatomicaId> parts) {
        SequencedSet<AnatomicaId> next = new LinkedHashSet<>(parts);
        if (mode == Mode.SINGLE && next.size() > 1) {
            throw new IllegalArgumentException("SINGLE selection mode allows one part, got " + next);
        }
        if (List.copyOf(selected).equals(List.copyOf(next))) {
            return false;
        }
        selected.clear();
        selected.addAll(next);
        return true;
    }

    /** An immutable copy in selection order. */
    public SequencedSet<AnatomicaId> selected() {
        return Collections.unmodifiableSequencedSet(new LinkedHashSet<>(selected));
    }
}
