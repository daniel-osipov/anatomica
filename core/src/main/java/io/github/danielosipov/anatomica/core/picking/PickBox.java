package io.github.danielosipov.anatomica.core.picking;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Objects;

/**
 * One hit-testable box of a rendered body.
 *
 * @param part the body part this box selects
 * @param toGui transform from the box's local space to GUI pixels (GUI z grows towards the viewer)
 * @param bounds the box in local space
 * @param marker {@code true} for a small marker (eye, ear) placed on a bone; see {@link BodyPicker}
 */
public record PickBox(AnatomicaId part, Affine toGui, Box bounds, boolean marker) {
    public PickBox {
        Objects.requireNonNull(part, "part");
        Objects.requireNonNull(toGui, "toGui");
        Objects.requireNonNull(bounds, "bounds");
    }
}
