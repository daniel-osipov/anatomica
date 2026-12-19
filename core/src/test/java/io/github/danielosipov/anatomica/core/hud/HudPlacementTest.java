package io.github.danielosipov.anatomica.core.hud;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HudPlacementTest {
    @Test
    void offsetsPointInwardFromTheAnchoredCorner() {
        assertEquals(new HudPlacement.Position(4, 6), HudPlacement.place(HudPlacement.Anchor.TOP_LEFT, 400, 300, 50, 20, 4, 6));
        assertEquals(new HudPlacement.Position(346, 6), HudPlacement.place(HudPlacement.Anchor.TOP_RIGHT, 400, 300, 50, 20, 4, 6));
        assertEquals(new HudPlacement.Position(4, 274), HudPlacement.place(HudPlacement.Anchor.BOTTOM_LEFT, 400, 300, 50, 20, 4, 6));
        assertEquals(new HudPlacement.Position(346, 274), HudPlacement.place(HudPlacement.Anchor.BOTTOM_RIGHT, 400, 300, 50, 20, 4, 6));
    }

    @Test
    void theBoxIsClampedOntoTheScreen() {
        assertEquals(new HudPlacement.Position(0, 0), HudPlacement.place(HudPlacement.Anchor.TOP_LEFT, 400, 300, 50, 20, -30, -30));
        assertEquals(new HudPlacement.Position(350, 280), HudPlacement.place(HudPlacement.Anchor.TOP_LEFT, 400, 300, 50, 20, 999, 999));
        assertEquals(new HudPlacement.Position(0, 0), HudPlacement.place(HudPlacement.Anchor.BOTTOM_RIGHT, 40, 10, 50, 20, 0, 0),
                "A box larger than the screen starts at the top-left");
    }

    /** Hotbar and status bars: 182 wide, centred, 39 high at the bottom of a 400x300 screen. */
    private static final HudPlacement.Area HOTBAR = new HudPlacement.Area(109, 261, 182, 39);

    @Test
    void aBoxOverlappingTheKeepOutAreaMovesAboveIt() {
        // 150 wide at the bottom-right of a 400-wide screen reaches x = 246, into the hotbar column.
        assertEquals(new HudPlacement.Position(246, 241),
                HudPlacement.place(HudPlacement.Anchor.BOTTOM_RIGHT, 400, 300, 150, 20, 4, 6, HOTBAR),
                "Bottom anchors move above it");
        assertEquals(new HudPlacement.Position(4, 241),
                HudPlacement.place(HudPlacement.Anchor.TOP_LEFT, 400, 300, 150, 20, 4, 270, HOTBAR),
                "Any anchor moves above it: the hotbar sits at the bottom");
    }

    @Test
    void aBoxBesideTheKeepOutAreaStaysPut() {
        assertEquals(new HudPlacement.Position(346, 274),
                HudPlacement.place(HudPlacement.Anchor.BOTTOM_RIGHT, 400, 300, 50, 20, 4, 6, HOTBAR));
    }
}
