package io.github.danielosipov.anatomica.api.runtime;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * An active ability offered by an installed implant instance.
 *
 * @param abilityId the ability ID (the implant's namespace plus the effect key)
 * @param input how it is triggered
 * @param cooldownTicks cooldown after each activation
 * @param costs pool resources spent per activation
 * @param cooldownRemainingTicks ticks until it is ready again (0 if ready)
 * @param toggleOn for a toggle ability (Spec 8.3) whether it is on; empty for a one-shot ability
 */
public record AbilityInfo(ResourceLocation abilityId, AbilityInput input, long cooldownTicks,
        Map<ResourceLocation, Double> costs, long cooldownRemainingTicks, Optional<Boolean> toggleOn) {
    /**
     * Validates record invariants and copies costs.
     */
    public AbilityInfo {
        Objects.requireNonNull(abilityId, "abilityId");
        Objects.requireNonNull(input, "input");
        costs = Map.copyOf(costs);
        Objects.requireNonNull(toggleOn, "toggleOn");
    }

    /**
     * Creates the info of a one-shot ability.
     *
     * @param abilityId the ability ID
     * @param input how it is triggered
     * @param cooldownTicks cooldown after each activation
     * @param costs pool resources spent per activation
     * @param cooldownRemainingTicks ticks until it is ready again
     */
    public AbilityInfo(ResourceLocation abilityId, AbilityInput input, long cooldownTicks,
            Map<ResourceLocation, Double> costs, long cooldownRemainingTicks) {
        this(abilityId, input, cooldownTicks, costs, cooldownRemainingTicks, Optional.empty());
    }

    /**
     * Returns whether the ability is a toggle.
     *
     * @return {@code true} for a toggle ability
     */
    public boolean isToggle() {
        return toggleOn.isPresent();
    }
}
