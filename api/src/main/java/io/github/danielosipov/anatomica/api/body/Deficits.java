package io.github.danielosipov.anatomica.api.body;

import net.minecraft.resources.ResourceLocation;

/**
 * The identifiers of the deficit rules Anatomica ships (Spec 9.2). Datapacks may patch them or add more.
 */
public final class Deficits {
    private static final String NS = "anatomica";

    /** The left hand is missing. */
    public static final ResourceLocation LEFT_HAND_MISSING = id("left_hand_missing");
    /** The right hand is missing. */
    public static final ResourceLocation RIGHT_HAND_MISSING = id("right_hand_missing");
    /** Both hands are missing; replaces the one-hand rules. */
    public static final ResourceLocation BOTH_HANDS_MISSING = id("both_hands_missing");
    /** Exactly one leg is missing. */
    public static final ResourceLocation ONE_LEG_MISSING = id("one_leg_missing");
    /** Both legs are missing; replaces {@link #ONE_LEG_MISSING}. */
    public static final ResourceLocation BOTH_LEGS_MISSING = id("both_legs_missing");
    /** The left eye is missing. */
    public static final ResourceLocation LEFT_EYE_MISSING = id("left_eye_missing");
    /** The right eye is missing. */
    public static final ResourceLocation RIGHT_EYE_MISSING = id("right_eye_missing");
    /** Both eyes are missing; replaces the one-eye rules. */
    public static final ResourceLocation BOTH_EYES_MISSING = id("both_eyes_missing");
    /** The left ear is missing. */
    public static final ResourceLocation LEFT_EAR_MISSING = id("left_ear_missing");
    /** The right ear is missing. */
    public static final ResourceLocation RIGHT_EAR_MISSING = id("right_ear_missing");
    /** Both ears are missing; replaces the one-ear rules. */
    public static final ResourceLocation BOTH_EARS_MISSING = id("both_ears_missing");
    /** No circulation: lethal after a grace period. */
    public static final ResourceLocation NO_CIRCULATION = id("no_circulation");
    /** No respiration: lethal after a grace period. */
    public static final ResourceLocation NO_RESPIRATION = id("no_respiration");
    /** No digestion: food gives no nutrition. */
    public static final ResourceLocation NO_DIGESTION = id("no_digestion");
    /** No skin: more damage from every source that armor can reduce. Not lethal. */
    public static final ResourceLocation NO_SKIN = id("no_skin");

    private Deficits() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }
}
