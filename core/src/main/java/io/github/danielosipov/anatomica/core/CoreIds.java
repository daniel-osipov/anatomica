package io.github.danielosipov.anatomica.core;

import java.util.List;

/**
 * Built-in identifiers in the {@code anatomica} namespace for pure-Java domain logic.
 */
public final class CoreIds {
    public static final String NAMESPACE = "anatomica";

    public static final AnatomicaId LEFT_ARM = id("left_arm");
    public static final AnatomicaId RIGHT_ARM = id("right_arm");
    public static final AnatomicaId LEFT_LEG = id("left_leg");
    public static final AnatomicaId RIGHT_LEG = id("right_leg");
    public static final AnatomicaId LEFT_EYE = id("left_eye");
    public static final AnatomicaId RIGHT_EYE = id("right_eye");
    public static final AnatomicaId LEFT_EAR = id("left_ear");
    public static final AnatomicaId RIGHT_EAR = id("right_ear");
    public static final AnatomicaId HEART = id("heart");
    public static final AnatomicaId LUNGS = id("lungs");
    public static final AnatomicaId DIGESTION = id("digestion");
    public static final AnatomicaId SKIN = id("skin");
    public static final AnatomicaId SKELETON = id("skeleton");
    public static final AnatomicaId MUSCLES = id("muscles");
    public static final AnatomicaId NERVOUS_SYSTEM = id("nervous_system");
    public static final AnatomicaId BRAIN = id("brain");
    public static final AnatomicaId HEAD = id("head");
    public static final AnatomicaId TORSO = id("torso");

    public static final AnatomicaId LEFT_HAND = id("left_hand");
    public static final AnatomicaId RIGHT_HAND = id("right_hand");
    public static final AnatomicaId LEFT_LOCOMOTION = id("left_locomotion");
    public static final AnatomicaId RIGHT_LOCOMOTION = id("right_locomotion");
    public static final AnatomicaId LEFT_SIGHT = id("left_sight");
    public static final AnatomicaId RIGHT_SIGHT = id("right_sight");
    public static final AnatomicaId LEFT_HEARING = id("left_hearing");
    public static final AnatomicaId RIGHT_HEARING = id("right_hearing");
    public static final AnatomicaId CIRCULATION = id("circulation");
    public static final AnatomicaId RESPIRATION = id("respiration");
    public static final AnatomicaId DIGESTION_FN = id("digestion");
    public static final AnatomicaId INTEGUMENT = id("integument");

    public static final AnatomicaId PERMANENT_MARKER = id("permanent");

    /** Inactive reason of a temporary disable (Spec 8.4). */
    public static final AnatomicaId DISABLED_REASON = id("disabled");
    /** Inactive reason of power upkeep (Spec 6.2); recomputed, never stored. */
    public static final AnatomicaId UNPOWERED_REASON = id("unpowered");
    /** Effect-level inactive reason of a toggle ability that is off (Spec 8.3). */
    public static final AnatomicaId TOGGLED_OFF_REASON = id("toggled_off");

    /** Implant tag: the implant is biological and decays once removed (Spec 12.1). */
    public static final AnatomicaId BIOLOGICAL_TAG = id("biological");

    public static final List<AnatomicaId> DEFAULT_FUNCTION_IDS = List.of(
            LEFT_HAND, RIGHT_HAND, LEFT_LOCOMOTION, RIGHT_LOCOMOTION,
            LEFT_SIGHT, RIGHT_SIGHT, LEFT_HEARING, RIGHT_HEARING,
            CIRCULATION, RESPIRATION, DIGESTION_FN, INTEGUMENT
    );

    /** The standard deficit rules shipped under {@code data/anatomica/anatomica/deficit/} (Spec 9.2). */
    public static final List<AnatomicaId> DEFAULT_DEFICIT_IDS = List.of(
            id("left_hand_missing"), id("right_hand_missing"), id("both_hands_missing"),
            id("one_leg_missing"), id("both_legs_missing"),
            id("left_eye_missing"), id("right_eye_missing"), id("both_eyes_missing"),
            id("left_ear_missing"), id("right_ear_missing"), id("both_ears_missing"),
            id("no_circulation"), id("no_respiration"), id("no_digestion"),
            id("no_skin")
    );

    private CoreIds() {}

    public static AnatomicaId id(String path) {
        return AnatomicaId.of(NAMESPACE, path);
    }
}
