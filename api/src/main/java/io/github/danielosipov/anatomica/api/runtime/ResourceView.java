package io.github.danielosipov.anatomica.api.runtime;

import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * The state of one resource on a body.
 */
public sealed interface ResourceView {
    /**
     * Returns the resource ID.
     *
     * @return the resource ID
     */
    ResourceLocation id();

    /**
     * A capacity summed from installed implants.
     *
     * @param id the resource ID
     * @param used the summed cost of attached implants, disabled ones included
     * @param max the base max plus bonuses of attached, enabled implants
     * @param tier the highest overflow tier reached, if {@code used} exceeds {@code max}
     */
    record Allocation(ResourceLocation id, double used, double max, Optional<String> tier) implements ResourceView {
        /**
         * Validates record invariants.
         */
        public Allocation {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(tier, "tier");
        }
    }

    /**
     * A consumable bounded by {@code [0, max]}.
     *
     * @param id the resource ID
     * @param current the current value
     * @param max the base max plus bonuses of attached, enabled implants
     * @param netRatePerTick regeneration minus drain per tick
     */
    record Pool(ResourceLocation id, double current, double max, double netRatePerTick) implements ResourceView {
        /**
         * Validates record invariants.
         */
        public Pool {
            Objects.requireNonNull(id, "id");
        }
    }
}
