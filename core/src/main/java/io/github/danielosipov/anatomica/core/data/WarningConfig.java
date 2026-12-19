package io.github.danielosipov.anatomica.core.data;

/**
 * {@code model/warning.json}: the asset-free vital grace warning (Spec 9.7).
 *
 * @param vignettePulseTicks length of one vignette pulse
 * @param vignetteMaxAlpha strongest vignette opacity, in {@code (0, 1]}
 * @param vignetteColor RGB colour of the vignette
 */
public record WarningConfig(int vignettePulseTicks, double vignetteMaxAlpha, int vignetteColor) {}
