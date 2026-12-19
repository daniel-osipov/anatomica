package io.github.danielosipov.anatomica.core.data;

/**
 * {@code model/power.json}: power upkeep (Spec 6.2).
 *
 * @param defaultRestartAbove {@code restart_above} of upkeep that does not set it, as a fraction of the pool's max
 * @param maxCatchUpSteps how many power changes one pass resolves after a long absence; the rest of the span runs at
 *        the rates in effect then. Repeating on/off cycles are skipped and count once
 */
public record PowerConfig(double defaultRestartAbove, int maxCatchUpSteps) {
    public PowerConfig {
        if (!(defaultRestartAbove > 0.0 && defaultRestartAbove <= 1.0) || maxCatchUpSteps <= 0) {
            throw new IllegalArgumentException("default_restart_above must be in (0, 1], max_catch_up_steps > 0");
        }
    }
}
