package io.github.danielosipov.anatomica.api.body;

import net.minecraft.resources.ResourceLocation;

/**
 * The 12 default anatomical function identifiers in the {@code anatomica} namespace.
 */
public final class Functions {
    private static final String NS = "anatomica";

    /** Ability to use and manipulate with the left hand/arm. */
    public static final ResourceLocation LEFT_HAND = id("left_hand");
    /** Ability to use and manipulate with the right hand/arm. */
    public static final ResourceLocation RIGHT_HAND = id("right_hand");
    /** Locomotion capability provided by the left leg. */
    public static final ResourceLocation LEFT_LOCOMOTION = id("left_locomotion");
    /** Locomotion capability provided by the right leg. */
    public static final ResourceLocation RIGHT_LOCOMOTION = id("right_locomotion");
    /** Sight capability for the left side of the visual field. */
    public static final ResourceLocation LEFT_SIGHT = id("left_sight");
    /** Sight capability for the right side of the visual field. */
    public static final ResourceLocation RIGHT_SIGHT = id("right_sight");
    /** Hearing capability for the left ear. */
    public static final ResourceLocation LEFT_HEARING = id("left_hearing");
    /** Hearing capability for the right ear. */
    public static final ResourceLocation RIGHT_HEARING = id("right_hearing");
    /** Vital blood circulation capability. */
    public static final ResourceLocation CIRCULATION = id("circulation");
    /** Vital respiration capability. */
    public static final ResourceLocation RESPIRATION = id("respiration");
    /** Digestive nutrition capability. */
    public static final ResourceLocation DIGESTION = id("digestion");
    /** Protective skin. While it is missing, the body takes more damage and shows muscle (Spec 9.13, 11.7). */
    public static final ResourceLocation INTEGUMENT = id("integument");

    private Functions() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }
}
