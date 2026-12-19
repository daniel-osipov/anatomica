package io.github.danielosipov.anatomica.core.data;

/**
 * {@code model/hearing.json}: audio with one missing ear (Spec 9.11).
 *
 * @param oneSidedVolume volume factor for sounds redirected to the hearing side, in {@code [0, 1]}
 * @param monoVolume volume factor for sounds collapsed to mono, in {@code [0, 1]}
 */
public record HearingConfig(double oneSidedVolume, double monoVolume) {}
