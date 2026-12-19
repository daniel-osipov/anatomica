package io.github.danielosipov.anatomica.internal.runtime;

import io.github.danielosipov.anatomica.api.effect.EffectContext;
import io.github.danielosipov.anatomica.core.effect.EffectAction;
import java.util.Optional;
import net.minecraft.world.entity.Entity;

/**
 * Resolves an action's {@code target} (Spec 8.2): {@code self} is the holder and {@code other} the other entity of
 * the event; {@code attacker} and {@code target} are roles in the damage event of a damage hook (the holder attacks in
 * {@code on_attack} and is hit in {@code on_damage_taken} and {@code on_incoming_damage}) and resolve to nothing for
 * other triggers.
 */
public final class ActionTargets {
    private ActionTargets() {}

    public static Optional<Entity> resolve(EffectAction.Target target, EffectContext context) {
        return switch (target) {
            case SELF -> Optional.of(context.holder());
            case OTHER -> context.other();
            case ATTACKER -> switch (context.trigger()) {
                case ATTACK -> Optional.of(context.holder());
                case DAMAGE_TAKEN, INCOMING_DAMAGE -> context.other();
                default -> Optional.empty();
            };
            case TARGET -> switch (context.trigger()) {
                case ATTACK -> context.other();
                case DAMAGE_TAKEN, INCOMING_DAMAGE -> Optional.of(context.holder());
                default -> Optional.empty();
            };
        };
    }
}
