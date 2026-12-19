package io.github.danielosipov.anatomica.core.picking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class BodyPickerTest {
    private static final AnatomicaId HEAD = AnatomicaId.parse("anatomica:head");
    private static final AnatomicaId EYE = AnatomicaId.parse("anatomica:left_eye");
    private static final AnatomicaId EAR = AnatomicaId.parse("anatomica:left_ear");
    private static final AnatomicaId ARM = AnatomicaId.parse("anatomica:left_arm");

    /** Head bone pixels like the player model: the face is local -Z. */
    private static final Box HEAD_BOX = new Box(-4, -8, -4, 4, 0, 4);
    private static final Box EYE_BOX = Box.fromSize(1, -4, -4.5, 2, 1, 1);
    private static final Box EAR_BOX = Box.fromSize(4, -5, -1, 0.75, 2, 2);

    /** Viewer looks at the face: local -Z becomes GUI +Z (towards the viewer). */
    private static final Affine FRONT = Affine.rowMajor(
            1, 0, 0, 0,
            0, 1, 0, 0,
            0, 0, -1, 0);
    /** Viewer looks at the back of the head (rotated 180° around Y). */
    private static final Affine BACK = Affine.rowMajor(
            -1, 0, 0, 0,
            0, 1, 0, 0,
            0, 0, 1, 0);

    private static List<PickBox> head(Affine view) {
        return List.of(
                new PickBox(HEAD, view, HEAD_BOX, false),
                new PickBox(EYE, view, EYE_BOX, true),
                new PickBox(EAR, view, EAR_BOX, true));
    }

    @Test
    void hitsInsideAndOnTheEdgeButNotOutside() {
        List<PickBox> boxes = List.of(new PickBox(HEAD, Affine.IDENTITY, new Box(0, 0, 0, 10, 10, 10), false));
        assertEquals(Optional.of(HEAD), BodyPicker.pick(boxes, 5, 5));
        assertEquals(Optional.of(HEAD), BodyPicker.pick(boxes, 10, 5));
        assertEquals(Optional.empty(), BodyPicker.pick(boxes, 10.01, 5));
        assertEquals(Optional.empty(), BodyPicker.pick(List.of(), 5, 5));
    }

    @Test
    void frontMostBoxWins() {
        List<PickBox> boxes = List.of(
                new PickBox(HEAD, Affine.IDENTITY, new Box(0, 0, 0, 10, 10, 1), false),
                new PickBox(ARM, Affine.IDENTITY, new Box(0, 0, 5, 10, 10, 6), false));
        assertEquals(Optional.of(ARM), BodyPicker.pick(boxes, 5, 5));
        assertEquals(Optional.of(ARM), BodyPicker.pick(boxes.reversed(), 5, 5));
    }

    @Test
    void markerWinsOnTheFaceButNotThroughTheBackOfTheHead() {
        // Eye centre is at local x = 2; seen from behind it projects to GUI x = -2.
        assertEquals(Optional.of(EYE), BodyPicker.pick(head(FRONT), 2, -3.5));
        assertEquals(Optional.of(HEAD), BodyPicker.pick(head(BACK), -2, -3.5));
        assertEquals(Optional.of(HEAD), BodyPicker.pick(head(FRONT), -2, -3.5));
    }

    @Test
    void markerOverhangingItsBoneWinsOnItsOwnFromEitherSide() {
        assertEquals(Optional.of(EAR), BodyPicker.pick(head(FRONT), 4.5, -4));
        assertEquals(Optional.of(EAR), BodyPicker.pick(head(BACK), -4.5, -4));
    }

    @Test
    void boneInFrontOfAMarkerWins() {
        List<PickBox> boxes = new java.util.ArrayList<>(head(FRONT));
        boxes.add(new PickBox(ARM, Affine.IDENTITY, new Box(0, -6, 10, 4, 0, 12), false));
        assertEquals(Optional.of(ARM), BodyPicker.pick(boxes, 2, -3.5));
    }

    @Test
    void worksThroughRotationScaleAndTranslation() {
        double c = Math.cos(Math.toRadians(30));
        double s = Math.sin(Math.toRadians(30));
        // GUI = translate(100, 50, 0) · scale(5) · rotateY(30°)
        Affine view = Affine.rowMajor(
                5 * c, 0, 5 * s, 100,
                0, 5, 0, 50,
                -5 * s, 0, 5 * c, 0);
        double[] gui = view.transformPoint(1, 2, 3);
        double[] back = view.inverse().orElseThrow().transformPoint(gui[0], gui[1], gui[2]);
        assertEquals(1, back[0], 1e-9);
        assertEquals(2, back[1], 1e-9);
        assertEquals(3, back[2], 1e-9);

        List<PickBox> boxes = List.of(new PickBox(HEAD, view, new Box(-1, -1, -1, 1, 1, 1), false));
        assertEquals(Optional.of(HEAD), BodyPicker.pick(boxes, 100, 50));
        assertEquals(Optional.empty(), BodyPicker.pick(boxes, 100 + 5 * 1.5, 50));
    }

    @Test
    void degenerateTransformsAreSkipped() {
        Affine flat = Affine.rowMajor(
                1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 0, 0);
        assertTrue(flat.inverse().isEmpty());
        List<PickBox> boxes = List.of(
                new PickBox(ARM, flat, new Box(0, 0, 0, 10, 10, 10), false),
                new PickBox(HEAD, Affine.IDENTITY, new Box(0, 0, 0, 10, 10, 1), false));
        assertEquals(Optional.of(HEAD), BodyPicker.pick(boxes, 5, 5));
    }

    @Test
    void boxRejectsInvertedOrNonFiniteBounds() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> new Box(1, 0, 0, 0, 1, 1));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new Box(0, 0, 0, Double.NaN, 1, 1));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> Box.fromSize(0, 0, 0, 0, 1, 1));
    }
}
