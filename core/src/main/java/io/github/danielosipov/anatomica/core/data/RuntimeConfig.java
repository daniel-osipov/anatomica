package io.github.danielosipov.anatomica.core.data;

/**
 * {@code model/runtime.json}: cadence of lazy runtime work and continuous mob effect refreshing (Spec 6, 8.1).
 *
 * @param pollIntervalTicks how often pools, maturation stages, and continuous effects are resolved per holder
 * @param mobEffectDurationTicks duration given to library-owned continuous mob effects
 * @param mobEffectRefreshBelowTicks refresh them once their remaining duration falls below this
 */
public record RuntimeConfig(int pollIntervalTicks, int mobEffectDurationTicks, int mobEffectRefreshBelowTicks) {
    public RuntimeConfig {
        if (pollIntervalTicks <= 0 || mobEffectDurationTicks <= 0 || mobEffectRefreshBelowTicks <= 0) {
            throw new IllegalArgumentException("Runtime config values must be > 0");
        }
    }
}
