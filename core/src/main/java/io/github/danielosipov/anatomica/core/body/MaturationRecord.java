package io.github.danielosipov.anatomica.core.body;

/**
 * Persisted maturation counter progress on an installed implant instance.
 */
public record MaturationRecord(
        long startedWorldTime,
        long startedPlayTime,
        long elapsedTicks,
        int reachedStage
) {
    public MaturationRecord {
        if (elapsedTicks < 0) {
            throw new IllegalArgumentException("elapsedTicks must be >= 0");
        }
    }
}
