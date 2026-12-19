package io.github.danielosipov.anatomica.core.resource;

/**
 * How one implant takes part in one resource (Spec 6).
 *
 * @param cost allocation reserved while attached (also while disabled)
 * @param maxBonus added to the resource's max while attached and not disabled
 * @param drainPerTick pool drain while attached and not disabled
 * @param regenPerTick pool regeneration while attached and not disabled
 */
public record ImplantResourceUse(double cost, double maxBonus, double drainPerTick, double regenPerTick) {
    public ImplantResourceUse {
        for (double v : new double[] {cost, maxBonus, drainPerTick, regenPerTick}) {
            if (!Double.isFinite(v) || v < 0.0) {
                throw new IllegalArgumentException("Resource use values must be finite and >= 0, was " + v);
            }
        }
    }
}
