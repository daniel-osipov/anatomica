package io.github.danielosipov.anatomica.core.effect;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A one-shot action run by an event hook, an overflow tier hook, or an active ability (Spec 8.2). Level-valued
 * parameters are resolved with the number of active copies of the implant (1 for tiers and deficits).
 */
public sealed interface EffectAction {
    /**
     * Who an action applies to: the body holder, the other entity of the triggering event, or a role in the damage
     * event of a damage hook ({@code attacker} hits {@code target}; empty for other triggers).
     */
    enum Target {
        SELF("self"), OTHER("other"), ATTACKER("attacker"), TARGET("target");

        private final String wireName;

        Target(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }
    }

    /** Which installed instances a {@link Disable} action affects. */
    enum DisableTarget {
        SELF("self"), IMPLANT("implant"), TAG("tag");

        private final String wireName;

        DisableTarget(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }
    }

    /** Where a {@link Procedure} sends the items it removes. */
    enum Sink {
        DROP("drop"), CONSUME("consume"), INVENTORY("inventory");

        private final String wireName;

        Sink(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }
    }

    /** {@code anatomica:apply_mob_effect}: {@code duration} in ticks. */
    record ApplyMobEffect(AnatomicaId effect, LevelValue duration, LevelValue amplifier, Target target)
            implements EffectAction {
        public ApplyMobEffect {
            Objects.requireNonNull(effect, "effect");
            Objects.requireNonNull(duration, "duration");
            Objects.requireNonNull(amplifier, "amplifier");
            Objects.requireNonNull(target, "target");
        }
    }

    /** {@code anatomica:damage}: deals {@code amount} of {@code damageType}, caused by the holder unless it hits the holder. */
    record Damage(LevelValue amount, AnatomicaId damageType, Target target) implements EffectAction {
        public Damage {
            Objects.requireNonNull(amount, "amount");
            Objects.requireNonNull(damageType, "damageType");
            Objects.requireNonNull(target, "target");
        }
    }

    /** {@code anatomica:heal}. */
    record Heal(LevelValue amount, Target target) implements EffectAction {
        public Heal {
            Objects.requireNonNull(amount, "amount");
            Objects.requireNonNull(target, "target");
        }
    }

    /** {@code anatomica:remove_mob_effect}: effect IDs or {@code #tags}. */
    record RemoveMobEffect(List<String> effects, Target target) implements EffectAction {
        public RemoveMobEffect {
            effects = List.copyOf(effects);
            Objects.requireNonNull(target, "target");
        }
    }

    /** {@code anatomica:air}: adds {@code amount} air ticks, or sets the air supply to it. */
    record Air(LevelValue amount, boolean set, Target target) implements EffectAction {
        public Air {
            Objects.requireNonNull(amount, "amount");
            Objects.requireNonNull(target, "target");
        }
    }

    /** {@code anatomica:food}: adds hunger and saturation and causes exhaustion (players only). */
    record Food(LevelValue hunger, LevelValue saturation, LevelValue exhaustion, Target target) implements EffectAction {
        public Food {
            Objects.requireNonNull(hunger, "hunger");
            Objects.requireNonNull(saturation, "saturation");
            Objects.requireNonNull(exhaustion, "exhaustion");
            Objects.requireNonNull(target, "target");
        }
    }

    /** {@code anatomica:impulse}: adds {@code (x, y, z) * scale} to the velocity, in world or look space. */
    record Impulse(double x, double y, double z, LevelValue scale, boolean relativeToLook, Target target)
            implements EffectAction {
        public Impulse {
            Objects.requireNonNull(scale, "scale");
            Objects.requireNonNull(target, "target");
        }
    }

    /** {@code anatomica:ignite}: sets on fire for {@code seconds}. */
    record Ignite(LevelValue seconds, Target target) implements EffectAction {
        public Ignite {
            Objects.requireNonNull(seconds, "seconds");
            Objects.requireNonNull(target, "target");
        }
    }

    /** {@code anatomica:extinguish}. */
    record Extinguish(Target target) implements EffectAction {
        public Extinguish {
            Objects.requireNonNull(target, "target");
        }
    }

    /** {@code anatomica:run_function}: runs a datapack function as the target, at its position. */
    record RunFunction(AnatomicaId function, Target target) implements EffectAction {
        public RunFunction {
            Objects.requireNonNull(function, "function");
            Objects.requireNonNull(target, "target");
        }
    }

    /**
     * {@code anatomica:disable}: disables the triggering instance, every instance of an implant, or every instance
     * carrying a tag; {@code random} picks one matching instance instead of all.
     */
    record Disable(DisableTarget target, Optional<AnatomicaId> id, boolean random, long durationTicks)
            implements EffectAction {
        public Disable {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(id, "id");
        }
    }

    /** {@code anatomica:resource_change}: adds {@code amount} (may be negative) to a pool resource. */
    record ResourceChange(AnatomicaId resource, LevelValue amount) implements EffectAction {
        public ResourceChange {
            Objects.requireNonNull(resource, "resource");
            Objects.requireNonNull(amount, "amount");
        }
    }

    /** {@code anatomica:procedure}: an instant procedure on the holder (Spec 7.7). */
    record Procedure(List<SurgeryStep> steps, boolean allowFatal, Sink sink) implements EffectAction {
        public Procedure {
            steps = List.copyOf(steps);
            Objects.requireNonNull(sink, "sink");
        }
    }

    /** A mod-registered action; {@code handle} is the object its factory parsed. */
    record Custom(AnatomicaId typeId, Object handle) implements EffectAction {
        public Custom {
            Objects.requireNonNull(typeId, "typeId");
            Objects.requireNonNull(handle, "handle");
        }
    }

    /** A custom action seen on a client that does not know its type; never executed there. */
    record Opaque(AnatomicaId typeId) implements EffectAction {
        public Opaque {
            Objects.requireNonNull(typeId, "typeId");
        }
    }
}
