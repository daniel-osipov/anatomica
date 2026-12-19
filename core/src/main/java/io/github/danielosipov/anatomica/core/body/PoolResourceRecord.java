package io.github.danielosipov.anatomica.core.body;

/**
 * Persisted Storage Format v1 state for a dynamic {@code pool} resource.
 *
 * @param attributeMax the value of the pool's {@code max_attribute} since this checkpoint (Spec 6), so the span until
 *        the next one is resolved with the max that applied
 */
public record PoolResourceRecord(double current, long lastUpdatedWorldTime, double attributeMax) {
    /** Without an attribute-based max. */
    public PoolResourceRecord(double current, long lastUpdatedWorldTime) {
        this(current, lastUpdatedWorldTime, 0.0);
    }
}
