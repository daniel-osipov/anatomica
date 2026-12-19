package io.github.danielosipov.anatomica.core.effect;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Combines the results of several {@code on_incoming_damage} hooks and deficit rules (Spec 8.1): {@code cancel} wins,
 * then every {@code add}, then the product of every {@code scale}; the result is never negative and always a finite
 * {@code float}. {@code reflect} fractions sum and apply to the damage the attacker dealt, whether or not the hit was
 * cancelled (a parry still strikes back).
 */
public final class IncomingDamage {
    private IncomingDamage() {}

    /** One hook's result with its level-based values resolved. */
    public record Contribution(boolean cancel, OptionalDouble scale, OptionalDouble add, OptionalDouble reflect) {
        public Contribution {
            Objects.requireNonNull(scale, "scale");
            Objects.requireNonNull(add, "add");
            Objects.requireNonNull(reflect, "reflect");
        }

        public static Contribution of(EffectBlock.IncomingResult result, int level) {
            return new Contribution(result.cancel(), resolve(result.scale(), level), resolve(result.add(), level),
                    resolve(result.reflect(), level));
        }

        /** A contribution that only scales, such as a deficit rule's {@code damage_taken} (Spec 9.13). */
        public static Contribution scale(double factor) {
            return new Contribution(false, OptionalDouble.of(factor), OptionalDouble.empty(), OptionalDouble.empty());
        }

        private static OptionalDouble resolve(Optional<LevelValue> value, int level) {
            return value.map(v -> OptionalDouble.of(v.at(level))).orElse(OptionalDouble.empty());
        }
    }

    /**
     * @param original the damage before any hook
     * @param amount the damage after all hooks ({@code 0} when cancelled)
     * @param reflectFraction the summed reflect fraction, at least {@code 0}
     */
    public record Outcome(double original, boolean cancelled, double amount, double reflectFraction) {
        /** The damage dealt back to the attacker. */
        public double reflectedDamage() {
            return original * reflectFraction;
        }

        /** Whether the damage amount or cancellation differs from the original hit. */
        public boolean changed() {
            return cancelled || Double.compare(amount, original) != 0;
        }
    }

    public static Outcome combine(double amount, List<Contribution> contributions) {
        boolean cancel = false;
        double add = 0.0;
        double scale = 1.0;
        double reflect = 0.0;
        for (Contribution c : contributions) {
            cancel |= c.cancel();
            add += c.add().orElse(0.0);
            scale *= c.scale().orElse(1.0);
            reflect += c.reflect().orElse(0.0);
        }
        // Vanilla turns infinite damage into NaN health, which never dies.
        double finite = Math.min(amount, Float.MAX_VALUE);
        double result = cancel ? 0.0 : Math.min(Float.MAX_VALUE, Math.max(0.0, (finite + add) * scale));
        return new Outcome(amount, cancel, result, Math.max(0.0, reflect));
    }
}
