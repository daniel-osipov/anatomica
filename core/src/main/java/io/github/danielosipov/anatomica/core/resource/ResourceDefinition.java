package io.github.danielosipov.anatomica.core.resource;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.effect.EffectSet;
import io.github.danielosipov.anatomica.core.hud.ResourceHud;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * A mod-defined resource from {@code anatomica/resource/} (Spec 6): an {@code allocation} capacity or a
 * {@code pool} consumable.
 */
public sealed interface ResourceDefinition {
    AnatomicaId id();

    double baseMax();

    /** Attribute whose current value is added to the max (Spec 6). */
    Optional<AnatomicaId> maxAttribute();

    /** When the owner HUD shows it (Spec 13). */
    ResourceHud hud();

    /**
     * Static capacity: implants reserve {@code cost} against {@code max}; overflow tiers attach effects while
     * {@code used - max > above}. The highest matching tier applies.
     */
    record Allocation(AnatomicaId id, double baseMax, List<OverflowTier> tiers, Optional<AnatomicaId> maxAttribute,
            ResourceHud hud) implements ResourceDefinition {
        /** Without a {@code max_attribute} and HUD setting. */
        public Allocation(AnatomicaId id, double baseMax, List<OverflowTier> tiers) {
            this(id, baseMax, tiers, Optional.empty(), ResourceHud.AUTO);
        }

        public Allocation {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(maxAttribute, "maxAttribute");
            Objects.requireNonNull(hud, "hud");
            requireNonNegative(baseMax, "base_max");
            tiers = List.copyOf(tiers);
            double previous = Double.NEGATIVE_INFINITY;
            for (OverflowTier tier : tiers) {
                if (tier.above() <= previous) {
                    throw new IllegalArgumentException("overflow tiers must be ordered by strictly ascending 'above'");
                }
                previous = tier.above();
            }
        }
    }

    /**
     * Consumable bounded by {@code [0, max]}, lazily regenerated on {@code world_time}.
     *
     * @param initial value of a new body's pool; empty means {@code max}
     */
    record Pool(AnatomicaId id, double baseMax, double baseRegenPerTick, OptionalDouble initial,
            Optional<AnatomicaId> maxAttribute, ResourceHud hud) implements ResourceDefinition {
        /** Without a {@code max_attribute} and HUD setting. */
        public Pool(AnatomicaId id, double baseMax, double baseRegenPerTick, OptionalDouble initial) {
            this(id, baseMax, baseRegenPerTick, initial, Optional.empty(), ResourceHud.AUTO);
        }

        public Pool {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(maxAttribute, "maxAttribute");
            Objects.requireNonNull(initial, "initial");
            Objects.requireNonNull(hud, "hud");
            requireNonNegative(baseMax, "base_max");
            if (!Double.isFinite(baseRegenPerTick)) {
                throw new IllegalArgumentException("base_regen_per_tick must be finite");
            }
            if (initial.isPresent()) {
                requireNonNegative(initial.getAsDouble(), "initial");
            }
        }
    }

    /** One soft-cap overflow tier; its ID is the key in {@code overflow_tiers}. */
    record OverflowTier(String id, double above, EffectSet effects) {
        public OverflowTier {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(effects, "effects");
            requireNonNegative(above, "above");
        }
    }

    private static void requireNonNegative(double value, String field) {
        if (!Double.isFinite(value) || value < 0.0) {
            throw new IllegalArgumentException(field + " must be finite and >= 0, was " + value);
        }
    }
}
