package io.github.danielosipov.anatomica.api.notification;

import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * A short message in the owner's HUD. How long it stays and how many show at once is set in {@code model/hud.json}.
 *
 * @param icon the item drawn in front of the text, or {@link ItemStack#EMPTY}
 * @param text the message, on one line
 * @param color the RGB text color, for example {@code 0xFFFFFF}; styled parts of the text keep theirs
 */
public record Notification(ItemStack icon, Component text, int color) {
    /**
     * Validates record invariants and copies the icon.
     */
    public Notification {
        icon = Objects.requireNonNull(icon, "icon").copy();
        Objects.requireNonNull(text, "text");
    }
}
