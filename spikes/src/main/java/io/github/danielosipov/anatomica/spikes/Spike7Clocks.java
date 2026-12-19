package io.github.danielosipov.anatomica.spikes;

import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/**
 * Spike 7: clocks (world_time / play_time) and clean removal of library-owned continuous mob effects.
 */
public final class Spike7Clocks {
    private Spike7Clocks() {}

    /** world_time: overworld game time, identical for every dimension. */
    public static long worldTime(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    /** play_time: the vanilla statistic, awarded once per server tick in {@code Player.tick}. */
    public static long playTime(ServerPlayer player) {
        return player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME));
    }

    /** Lazy elapsed math that never runs backwards. */
    public static long elapsed(long anchor, long now) {
        return Math.max(0L, now - anchor);
    }

    /**
     * Refreshes a library-owned continuous effect when it is missing or running low.
     *
     * @return true if the effect instance was (re)applied
     */
    public static boolean refreshOwned(LivingEntity entity, Holder<MobEffect> effect, int amplifier,
            int duration, int refreshBelow) {
        MobEffectInstance current = entity.getEffect(effect);
        if (current != null && (current.getAmplifier() > amplifier
                || (current.getAmplifier() == amplifier && current.getDuration() >= refreshBelow))) {
            return false;
        }
        return entity.addEffect(new MobEffectInstance(effect, duration, amplifier, false, false, true));
    }

    /**
     * Removes a library-owned effect only if the active instance is plausibly ours, restoring any hidden
     * (weaker, longer) instance that vanilla stacked underneath.
     *
     * @return true if our instance was removed
     */
    public static boolean removeOwned(LivingEntity entity, Holder<MobEffect> effect, int amplifier, int maxDuration) {
        MobEffectInstance current = entity.getEffect(effect);
        if (current == null || current.getAmplifier() != amplifier || current.getDuration() > maxDuration
                || current.isInfiniteDuration()) {
            return false;
        }
        MobEffectInstance hidden = hiddenOf(current);
        entity.removeEffect(effect);
        if (hidden != null) {
            entity.addEffect(hidden);
        }
        return true;
    }

    private static MobEffectInstance hiddenOf(MobEffectInstance instance) {
        // MobEffectInstance.Details is package-private; the public NBT codec exposes the hidden chain (0 ATs).
        if (!(instance.save() instanceof CompoundTag tag) || !tag.contains("hidden_effect", Tag.TAG_COMPOUND)) {
            return null;
        }
        CompoundTag hidden = tag.getCompound("hidden_effect").copy();
        hidden.putString("id", tag.getString("id"));
        return MobEffectInstance.load(hidden);
    }
}
