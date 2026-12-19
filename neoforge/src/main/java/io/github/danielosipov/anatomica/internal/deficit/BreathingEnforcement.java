package io.github.danielosipov.anatomica.internal.deficit;

import io.github.danielosipov.anatomica.core.deficit.DeficitConsequence;
import java.util.Optional;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingDrownEvent;

/**
 * Missing lungs drown the holder through vanilla breathing (Spec 9.14): the air bar drains on land as in water, and
 * vanilla deals drowning damage once it is empty. Registered on both sides, because the client ticks the local
 * player's air as well and would otherwise refill it between server updates.
 */
public final class BreathingEnforcement {
    private BreathingEnforcement() {}

    public static void onBreathe(LivingBreatheEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Optional<DeficitConsequence.NoBreathing> block = DeficitAccess.enforced(player).noBreathing();
        if (block.isEmpty()) {
            return;
        }
        if (block.get().respectWaterBreathing() && MobEffectUtil.hasWaterBreathing(player)) {
            return;
        }
        event.setCanBreathe(false);
    }

    public static void onDrown(LivingDrownEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        DeficitAccess.enforced(player).noBreathing()
                .ifPresent(block -> block.damage().ifPresent(damage -> event.setDamageAmount((float) damage)));
    }
}
