package io.github.danielosipov.anatomica.core.data;

/**
 * {@code model/sight.json}: the black overlay for a missing eye (Spec 9.10).
 *
 * @param coverage fraction of the screen width blacked out for one missing eye, in {@code (0, 1]}
 * @param softEdge fraction of the screen width used for a gradient at the overlay's inner edge, in {@code [0, 1]}
 */
public record SightConfig(double coverage, double softEdge) {}
