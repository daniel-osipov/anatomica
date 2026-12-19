package io.github.danielosipov.anatomica.core.data;

/**
 * {@code model/view.json}: limits and defaults of {@code anatomica:fov} and {@code anatomica:zoom} (Spec 8.1).
 *
 * @param fovMin lower limit of the combined FOV multiplier, above 0
 * @param fovMax upper limit of the combined FOV multiplier
 * @param zoomTransitionTicks default duration of a zoom transition
 * @param vignetteCoverage how far the zoom vignette reaches from each edge, as a fraction of the screen
 * @param vignetteAlpha opacity of the zoom vignette at the screen edge
 */
public record ViewConfig(double fovMin, double fovMax, int zoomTransitionTicks, double vignetteCoverage,
        double vignetteAlpha) {}
