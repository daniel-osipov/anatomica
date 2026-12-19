package io.github.danielosipov.anatomica.internal.decay;

import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Lazy decay resolution (Spec 12.1): a throttled inventory sweep and every opened container.
 */
public final class DecayEvents {
    private DecayEvents() {}

    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        int interval = AnatomicaRuntime.body().serverDataPack().model(ModelSections.DECAY).sweepIntervalTicks();
        if (player.tickCount % interval == 0) {
            FreshnessServiceImpl.INSTANCE.resolveAll(player.getInventory(), player.level().getGameTime());
        }
    }

    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long now = player.level().getGameTime();
        for (Slot slot : event.getContainer().slots) {
            ItemStack stack = slot.getItem();
            ItemStack resolved = FreshnessServiceImpl.INSTANCE.resolve(stack, now);
            if (resolved != stack) {
                slot.set(resolved);
            }
        }
    }
}
