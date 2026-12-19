package io.github.danielosipov.anatomica.spikes;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;

/**
 * Spike 12 client: a durability-style freshness bar on every item that carries the component.
 */
final class Spike12DecayClient {
    private Spike12DecayClient() {}

    static void onRegisterDecorations(RegisterItemDecorationsEvent event) {
        for (var item : BuiltInRegistries.ITEM) {
            event.register(item, (graphics, font, stack, x, y) -> {
                Spike12Decay.Freshness f = stack.get(Spike12Decay.FRESHNESS.get());
                var level = Minecraft.getInstance().level;
                if (f == null || level == null || stack.isBarVisible()) {
                    return false;
                }
                float fraction = f.remaining() <= 0 ? 0F : (float) f.remainingAt(level.getGameTime()) / f.remaining();
                int width = Math.round(13.0F * Mth.clamp(fraction, 0F, 1F));
                int color = f.rate() < 1.0F ? 0xFF55FFFF : Mth.hsvToRgb(fraction / 3.0F, 1.0F, 1.0F) | 0xFF000000;
                graphics.fill(x + 2, y + 13, x + 15, y + 15, 0xFF000000);
                graphics.fill(x + 2, y + 13, x + 2 + width, y + 14, color);
                return false;
            });
        }
    }
}
