package io.github.danielosipov.anatomica.internal.runtime;

import io.github.danielosipov.anatomica.core.body.BodyClock;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The single source of the Spec 6.1 clocks (Spike 7): {@code world_time} is the overworld game time (identical in
 * every dimension) and {@code play_time} is the Vanilla play-time statistic.
 */
public final class RuntimeClocks {
    private RuntimeClocks() {}

    /** A snapshot of both clocks for a server-side holder. Mobs have no statistics, so both are {@code world_time}. */
    public static BodyClock of(LivingEntity holder) {
        long worldTime = worldTime(holder.getServer());
        return BodyClock.fixed(worldTime, holder instanceof ServerPlayer player
                ? player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) : worldTime);
    }

    /**
     * A clock for client-side views: the client's level time mirrors the server's {@code world_time};
     * {@code play_time} is not synced and reads {@code 0}.
     */
    public static BodyClock client(Player player) {
        return BodyClock.fixed(player.level().getGameTime(), 0L);
    }

    public static long worldTime(MinecraftServer server) {
        return server.overworld().getGameTime();
    }
}
