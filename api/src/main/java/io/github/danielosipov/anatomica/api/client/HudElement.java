package io.github.danielosipov.anatomica.api.client;

import io.github.danielosipov.anatomica.api.body.BodyView;
import net.minecraft.client.gui.GuiGraphics;

/**
 * A mod's part of the owner HUD, registered with {@link RegisterHudElementsEvent}. Anatomica stacks all elements in one
 * box at the corner the player chose, draws the background, and hides the box with F1, for spectators, and when the
 * player or a data pack turned the HUD off. Every method is called on the render thread each frame, with the body of
 * the local player; keep them cheap.
 */
public interface HudElement {
    /**
     * Returns whether the element shows now. An invisible element takes no space and its size is not asked for.
     *
     * @param body the local player's body
     * @return {@code true} to show it
     */
    default boolean isVisible(BodyView body) {
        return true;
    }

    /**
     * Returns the width the element needs.
     *
     * @param body the local player's body
     * @return the width in GUI pixels
     */
    int width(BodyView body);

    /**
     * Returns the height of the element. Elements that do not fit on the screen are left out.
     *
     * @param body the local player's body
     * @return the height in GUI pixels; 0 shows nothing
     */
    int height(BodyView body);

    /**
     * Draws the element with its top left corner at ({@code x}, {@code y}).
     *
     * @param graphics the graphics
     * @param body the local player's body
     * @param x the left edge
     * @param y the top edge
     * @param width the width of the box, at least {@link #width}
     */
    void render(GuiGraphics graphics, BodyView body, int x, int y, int width);
}
