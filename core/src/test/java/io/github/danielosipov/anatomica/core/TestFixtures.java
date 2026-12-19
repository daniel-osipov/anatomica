package io.github.danielosipov.anatomica.core;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPackLoader;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Shared example datapack for implant, evaluator, and procedure tests.
 */
public final class TestFixtures {
    public static final AnatomicaId ARM_MOUNT = AnatomicaId.of("ex", "arm_mount");
    public static final AnatomicaId TORSO_MOUNT = AnatomicaId.of("ex", "torso_mount");
    public static final AnatomicaId MECHANICAL = AnatomicaId.of("ex", "mechanical");

    public static final AnatomicaId CYBER_ARM = AnatomicaId.of("ex", "cyber_arm");
    public static final AnatomicaId ARM_BLADE = AnatomicaId.of("ex", "arm_blade");
    public static final AnatomicaId SECONDARY_HEART = AnatomicaId.of("ex", "secondary_heart");
    public static final AnatomicaId BATTERY = AnatomicaId.of("ex", "battery");
    public static final AnatomicaId HOST_ORGAN = AnatomicaId.of("ex", "host_organ");
    public static final AnatomicaId DEAF_EAR = AnatomicaId.of("ex", "deaf_ear");
    public static final AnatomicaId OCCULOBE = AnatomicaId.of("ex", "occulobe");
    public static final AnatomicaId CYBER_LEG = AnatomicaId.of("ex", "cyber_leg");
    public static final AnatomicaId GUARDIAN = AnatomicaId.of("ex", "guardian");
    public static final AnatomicaId CYBER_HEART = AnatomicaId.of("ex", "cyber_heart");
    /** A replacement heart that provides no circulation (a vital rule stays active while it is installed). */
    public static final AnatomicaId DUD_HEART = AnatomicaId.of("ex", "dud_heart");

    private static final Map<AnatomicaId, String> IMPLANTS = Map.of(
            CYBER_ARM, """
                    {"kind":"replacement","targets":["anatomica:left_arm","anatomica:right_arm"],"tags":["ex:mechanical"],
                     "provided_slots":{"forearm":{"category":"ex:arm_mount"},"wrist":{"category":"ex:arm_mount"}}}""",
            ARM_BLADE, """
                    {"kind":"extension","slot_categories":["ex:arm_mount"],"tags":["ex:mechanical"],"visual":{}}""",
            SECONDARY_HEART, """
                    {"kind":"extension","slot_categories":["ex:torso_mount"],"tags":["anatomica:biological"],
                     "conditions":{"type":"anatomica:not","term":{"type":"anatomica:has_implant","implant":"self"}},
                     "effects":{"circ":{"type":"anatomica:provides_function","function":"anatomica:circulation"}},
                     "visual":{}}""",
            BATTERY, """
                    {"kind":"extension","slot_categories":["ex:torso_mount"],"tags":["ex:mechanical"]}""",
            HOST_ORGAN, """
                    {"kind":"extension","slot_categories":["ex:torso_mount"],
                     "provided_slots":{"downstream":{"category":"ex:torso_mount"}}}""",
            GUARDIAN, """
                    {"kind":"extension","slot_categories":["ex:torso_mount"],
                     "effects":{"save":{"type":"anatomica:prevent_death","health":4.0,"cooldown":100,
                                         "requirements":{"predicates":"ex:allowed"}}}}""",
            CYBER_LEG, """
                    {"kind":"replacement","targets":["anatomica:left_leg","anatomica:right_leg"],"tags":["ex:mechanical"]}""",
            DEAF_EAR, """
                    {"kind":"replacement","targets":["anatomica:left_ear"],"inherit_functions":false,"visual":{}}""",
            OCCULOBE, """
                    {"kind":"extension","slot_categories":["ex:torso_mount"],"conditions":[
                      {"type":"anatomica:part_state","part":"anatomica:left_eye","states":["natural"]},
                      {"type":"anatomica:part_state","part":"anatomica:right_eye","states":["natural"]}]}""",
            CYBER_HEART, """
                    {"kind":"replacement","targets":["anatomica:heart"],"tags":["ex:mechanical"]}""");

    private static final String BODY_PATCH = """
            {"parts":{
              "anatomica:torso":{"slots":{"a":{"category":"ex:torso_mount"},"b":{"category":"ex:torso_mount"}}},
              "anatomica:right_arm":{"slots":{"skin":{}}}}}""";

    private static volatile AnatomicaDataPack cached;

    private TestFixtures() {}

    public static AnatomicaDataPack pack() {
        AnatomicaDataPack current = cached;
        if (current == null) {
            List<String> errors = new ArrayList<>();
            Map<AnatomicaId, NamedJson> implants = new LinkedHashMap<>();
            IMPLANTS.forEach((id, json) -> implants.put(id, named(id.toString(), json)));
            implants.put(DUD_HEART, named(DUD_HEART.toString(), """
                    {"kind":"replacement","targets":["anatomica:heart"],"inherit_functions":false}"""));
            current = AnatomicaDataPackLoader.assemble(
                    TestDatapack.withBundledBody()
                            .with("anatomica/body_patches", AnatomicaId.of("ex", "body_patch"), BODY_PATCH)
                            .with("anatomica/slot_category", ARM_MOUNT, "{}")
                            .with("anatomica/slot_category", TORSO_MOUNT, "{}")
                            .with("anatomica/implant", implants),
                    AnatomicaDataPack.builtInDefault(),
                    errors::add).pack();
            if (!errors.isEmpty()) {
                throw new IllegalStateException("Fixture datapack invalid: " + errors);
            }
            cached = current;
        }
        return current;
    }

    public static NamedJson named(String source, String json) {
        return new NamedJson(source, JsonParser.parseString(json).getAsJsonObject());
    }

    public static Map<AnatomicaId, NamedJson> functions() {
        Map<AnatomicaId, NamedJson> fns = new LinkedHashMap<>();
        for (AnatomicaId id : CoreIds.DEFAULT_FUNCTION_IDS) {
            fns.put(id, bundled("data/anatomica/anatomica/function/" + id.path() + ".json"));
        }
        return fns;
    }

    public static NamedJson bundled(String path) {
        try (var in = TestFixtures.class.getClassLoader().getResourceAsStream(path)) {
            return new NamedJson(path, JsonParser.parseReader(
                    new InputStreamReader(Objects.requireNonNull(in, path), StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
