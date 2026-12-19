package io.github.danielosipov.anatomica.core.picking;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Collection;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Picks the body part under a GUI point (Spike 10).
 *
 * <p>The GUI projection is orthographic, so the mouse is the line through {@code (x, y)} along GUI z. Each box is
 * tested in its own local space; its visible surface is where the line leaves it towards the viewer. The front-most
 * bone wins. A marker wins only where its surface is at or in front of that bone's surface, so an eye cannot be
 * picked through the back of the head, while an ear that overhangs the head wins on its own.
 */
public final class BodyPicker {
    private BodyPicker() {}

    public static Optional<AnatomicaId> pick(Collection<PickBox> boxes, double x, double y) {
        PickBox bone = null;
        double boneZ = Double.NEGATIVE_INFINITY;
        PickBox marker = null;
        double markerZ = Double.NEGATIVE_INFINITY;
        for (PickBox box : boxes) {
            OptionalDouble z = visibleSurfaceZ(box, x, y);
            if (z.isEmpty()) {
                continue;
            }
            if (box.marker() && z.getAsDouble() > markerZ) {
                marker = box;
                markerZ = z.getAsDouble();
            } else if (!box.marker() && z.getAsDouble() > boneZ) {
                bone = box;
                boneZ = z.getAsDouble();
            }
        }
        if (marker != null && markerZ >= boneZ) {
            return Optional.of(marker.part());
        }
        return Optional.ofNullable(bone).map(PickBox::part);
    }

    /** GUI z of the box surface facing the viewer at {@code (x, y)}, or empty when the line misses the box. */
    static OptionalDouble visibleSurfaceZ(PickBox box, double x, double y) {
        Optional<Affine> toLocal = box.toGui().inverse();
        if (toLocal.isEmpty()) {
            return OptionalDouble.empty();
        }
        // The line starts at GUI z = 0 with a unit GUI z direction, so its parameter equals GUI z.
        double[] origin = toLocal.get().transformPoint(x, y, 0);
        double[] dir = toLocal.get().transformDirection(0, 0, 1);
        Box b = box.bounds();
        double[] min = {b.minX(), b.minY(), b.minZ()};
        double[] max = {b.maxX(), b.maxY(), b.maxZ()};
        double tMin = Double.NEGATIVE_INFINITY;
        double tMax = Double.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            if (dir[axis] == 0) {
                if (origin[axis] < min[axis] || origin[axis] > max[axis]) {
                    return OptionalDouble.empty();
                }
                continue;
            }
            double t1 = (min[axis] - origin[axis]) / dir[axis];
            double t2 = (max[axis] - origin[axis]) / dir[axis];
            tMin = Math.max(tMin, Math.min(t1, t2));
            tMax = Math.min(tMax, Math.max(t1, t2));
            if (tMin > tMax) {
                return OptionalDouble.empty();
            }
        }
        return OptionalDouble.of(tMax);
    }
}
