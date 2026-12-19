package io.github.danielosipov.anatomica.api.body;

import net.minecraft.resources.ResourceLocation;

/**
 * Standard body part, organ, and region identifiers in the {@code anatomica} namespace.
 */
public final class BodyParts {
    private static final String NS = "anatomica";

    /** Left arm (includes left hand). */
    public static final ResourceLocation LEFT_ARM = id("left_arm");
    /** Right arm (includes right hand). */
    public static final ResourceLocation RIGHT_ARM = id("right_arm");
    /** Left leg (includes left foot). */
    public static final ResourceLocation LEFT_LEG = id("left_leg");
    /** Right leg (includes right foot). */
    public static final ResourceLocation RIGHT_LEG = id("right_leg");

    /** Left eye organ. */
    public static final ResourceLocation LEFT_EYE = id("left_eye");
    /** Right eye organ. */
    public static final ResourceLocation RIGHT_EYE = id("right_eye");
    /** Left ear organ. */
    public static final ResourceLocation LEFT_EAR = id("left_ear");
    /** Right ear organ. */
    public static final ResourceLocation RIGHT_EAR = id("right_ear");
    /** Primary heart organ. */
    public static final ResourceLocation HEART = id("heart");
    /** Lungs organ. */
    public static final ResourceLocation LUNGS = id("lungs");
    /** Digestive system organ. */
    public static final ResourceLocation DIGESTION = id("digestion");

    /** Skin; removable, provides {@link Functions#INTEGUMENT}. */
    public static final ResourceLocation SKIN = id("skin");
    /** Non-removable skeletal system. */
    public static final ResourceLocation SKELETON = id("skeleton");
    /** Non-removable muscular system. */
    public static final ResourceLocation MUSCLES = id("muscles");
    /** Non-removable nervous system. */
    public static final ResourceLocation NERVOUS_SYSTEM = id("nervous_system");
    /** Non-removable brain system (extensible only). */
    public static final ResourceLocation BRAIN = id("brain");

    /** Non-removable head anatomical region (slot host). */
    public static final ResourceLocation HEAD = id("head");
    /** Non-removable torso anatomical region (slot host). */
    public static final ResourceLocation TORSO = id("torso");

    private BodyParts() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }
}
