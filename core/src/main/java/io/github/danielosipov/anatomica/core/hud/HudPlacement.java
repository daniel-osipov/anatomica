package io.github.danielosipov.anatomica.core.hud;

/** Places a HUD box at a screen corner; offsets point inward, and the box is kept on screen. */
public final class HudPlacement {
    /** The screen corner the HUD box is anchored to. */
    public enum Anchor { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

    /** Top-left corner of the box in GUI pixels. */
    public record Position(int x, int y) {}

    private HudPlacement() {}

    /** A screen rectangle in GUI pixels. */
    public record Area(int x, int y, int width, int height) {
        boolean overlaps(int otherX, int otherY, int otherWidth, int otherHeight) {
            return otherX < x + width && x < otherX + otherWidth && otherY < y + height && y < otherY + otherHeight;
        }
    }

    /**
     * Places the box like {@link #place(Anchor, int, int, int, int, int, int)}, then moves it above {@code keepOut}
     * (the hotbar and status bars at the bottom of the screen) if it would overlap it.
     */
    public static Position place(Anchor anchor, int screenWidth, int screenHeight, int boxWidth, int boxHeight,
            int offsetX, int offsetY, Area keepOut) {
        Position at = place(anchor, screenWidth, screenHeight, boxWidth, boxHeight, offsetX, offsetY);
        if (!keepOut.overlaps(at.x(), at.y(), boxWidth, boxHeight)) {
            return at;
        }
        return new Position(at.x(), clamp(keepOut.y() - boxHeight, screenHeight - boxHeight));
    }

    public static Position place(Anchor anchor, int screenWidth, int screenHeight, int boxWidth, int boxHeight,
            int offsetX, int offsetY) {
        boolean right = anchor == Anchor.TOP_RIGHT || anchor == Anchor.BOTTOM_RIGHT;
        boolean bottom = anchor == Anchor.BOTTOM_LEFT || anchor == Anchor.BOTTOM_RIGHT;
        int x = right ? screenWidth - boxWidth - offsetX : offsetX;
        int y = bottom ? screenHeight - boxHeight - offsetY : offsetY;
        return new Position(clamp(x, screenWidth - boxWidth), clamp(y, screenHeight - boxHeight));
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(value, max));
    }
}
