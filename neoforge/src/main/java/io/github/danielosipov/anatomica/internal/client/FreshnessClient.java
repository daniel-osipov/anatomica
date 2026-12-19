package io.github.danielosipov.anatomica.internal.client;

import io.github.danielosipov.anatomica.api.decay.Freshness;
import io.github.danielosipov.anatomica.core.decay.FreshnessState;
import io.github.danielosipov.anatomica.internal.content.AnatomicaContent;
import io.github.danielosipov.anatomica.internal.decay.FreshnessCodecs;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Asset-free freshness display for any item carrying {@code anatomica:freshness} (Spike 12). The client clock is
 * approximate; the server stays authoritative for conversion.
 */
final class FreshnessClient {
    private static final int BAR_WIDTH = 13;
    private static final int COOLED_COLOR = 0xFF55FFFF;
    private static final int BACKGROUND = 0xFF000000;
    private static final int TICKS_PER_SECOND = 20;

    private FreshnessClient() {}

    /** Decorators register per item, so cover every item that might carry the component. */
    static void onRegisterDecorations(RegisterItemDecorationsEvent event) {
        for (Item item : BuiltInRegistries.ITEM) {
            event.register(item, (graphics, font, stack, x, y) -> {
                Freshness freshness = stack.get(AnatomicaContent.FRESHNESS.get());
                var level = Minecraft.getInstance().level;
                if (freshness == null || level == null || stack.isBarVisible() || freshness.remainingTicks() == 0L) {
                    return false;
                }
                FreshnessState state = FreshnessCodecs.toCore(freshness);
                // Relative to the last checkpoint: the component stores no original total.
                float fraction = (float) state.remainingAt(level.getGameTime()) / state.remainingTicks();
                int width = Math.round(BAR_WIDTH * Mth.clamp(fraction, 0F, 1F));
                int color = state.decayRate() < 1.0 ? COOLED_COLOR : Mth.hsvToRgb(fraction / 3.0F, 1.0F, 1.0F) | BACKGROUND;
                graphics.fill(x + 2, y + 13, x + 2 + BAR_WIDTH, y + 15, BACKGROUND);
                graphics.fill(x + 2, y + 13, x + 2 + width, y + 14, color);
                return false;
            });
        }
    }

    static void onTooltip(ItemTooltipEvent event) {
        Freshness freshness = event.getItemStack().get(AnatomicaContent.FRESHNESS.get());
        if (freshness == null || event.getEntity() == null) {
            return;
        }
        FreshnessState state = FreshnessCodecs.toCore(freshness);
        long left = state.remainingAt(event.getEntity().level().getGameTime());
        long seconds = left / TICKS_PER_SECOND;
        Component line = left == 0L
                ? Component.translatable("anatomica.freshness.spoiled").withStyle(ChatFormatting.DARK_RED)
                : state.decayRate() < 1.0
                        ? Component.translatable("anatomica.freshness.cooled", seconds, state.decayRate())
                                .withStyle(ChatFormatting.AQUA)
                        : Component.translatable("anatomica.freshness.fresh", seconds).withStyle(ChatFormatting.GREEN);
        event.getToolTip().add(line);
    }
}
