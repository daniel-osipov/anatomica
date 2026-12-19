package io.github.danielosipov.anatomica.core;

import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPackLoader;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Datapack with resources, abilities, and maturation counters for M3 tests: a torso with slots {@code a}, {@code b}.
 */
public final class M3Fixtures {
    public static final AnatomicaId MOUNT = AnatomicaId.of("ex", "torso_mount");
    public static final AnatomicaId ENERGY = AnatomicaId.of("ex", "energy");
    public static final AnatomicaId CAPACITY = AnatomicaId.of("ex", "capacity");
    public static final AnatomicaId BATTERY = AnatomicaId.of("ex", "battery");
    public static final AnatomicaId GLAND = AnatomicaId.of("ex", "gland");
    public static final AnatomicaId SEED = AnatomicaId.of("ex", "seed");
    public static final AnatomicaId CHARGER = AnatomicaId.of("ex", "charger");
    public static final AnatomicaId DISCHARGE = AnatomicaId.of("ex", "discharge");
    public static final AnatomicaId HOP = AnatomicaId.of("ex", "hop");
    public static final AnatomicaId LAMP = AnatomicaId.of("ex", "lamp");
    public static final AnatomicaId GLOW = AnatomicaId.of("ex", "glow");
    public static final AnatomicaId FLASH = AnatomicaId.of("ex", "flash");
    public static final AnatomicaId GATED = AnatomicaId.of("ex", "gated");

    private static final Map<AnatomicaId, String> IMPLANTS = Map.of(
            BATTERY, """
                    {"kind":"extension","slot_categories":["ex:torso_mount"],
                     "resources":{"ex:energy":{"max_bonus":10},"ex:capacity":{"cost":3}},
                     "effects":{"discharge":{"type":"anatomica:active_ability","cooldown":40,"costs":{"ex:energy":6}},
                                "hop":{"type":"anatomica:active_ability","input":"mid_air_jump"}}}""",
            GLAND, """
                    {"kind":"extension","slot_categories":["ex:torso_mount"],"tags":["ex:organic"],
                     "resources":{"ex:capacity":{"cost":2}},
                     "maturation":{"seed":{"clock":"play_time","duration":300,"stages":[100,300],
                                           "extract":{"implant":"ex:seed","min_stage":2,"reset":true}},
                                   "plain":{"clock":"world_time","duration":50}}}""",
            CHARGER, """
                    {"kind":"extension","slot_categories":["ex:torso_mount"],"resources":{"ex:energy":{"regen_per_tick":0.1}}}""",
            LAMP, """
                    {"kind":"extension","slot_categories":["ex:torso_mount"],
                     "effects":{"light":{"type":"anatomica:mob_effect","effect":"minecraft:night_vision"},
                                "flash":{"type":"anatomica:active_ability"},
                                "glow":{"type":"anatomica:active_ability","mode":"toggle","initially":"off",
                                        "controls":["light","flash"],"costs":{"ex:energy":2},
                                        "drain_per_tick":{"ex:energy":0.5},"cooldown":5},
                                "gated":{"type":"anatomica:active_ability","requirements":{"predicates":"ex:never"}}}}""",
            SEED, """
                    {"kind":"extension","slot_categories":["ex:torso_mount"],
                     "conditions":{"type":"anatomica:cooldown","since":"last_procedure","clock":"play_time","ticks":100}}""");

    private M3Fixtures() {}

    public static AnatomicaDataPack pack() {
        return packWith(Map.of(), Map.of());
    }

    /** {@link #pack()} with more implants and resources; they must be valid. */
    public static AnatomicaDataPack packWith(Map<AnatomicaId, NamedJson> moreImplants,
            Map<AnatomicaId, NamedJson> moreResources) {
        List<String> errors = new ArrayList<>();
        AnatomicaDataPack pack = packWith(moreImplants, moreResources, errors);
        if (!errors.isEmpty()) {
            throw new IllegalStateException("M3 fixture datapack invalid: " + errors);
        }
        return pack;
    }

    public static AnatomicaDataPack packWith(Map<AnatomicaId, NamedJson> moreImplants,
            Map<AnatomicaId, NamedJson> moreResources, List<String> errors) {
        Map<AnatomicaId, NamedJson> implants = new LinkedHashMap<>();
        IMPLANTS.forEach((id, json) -> implants.put(id, TestFixtures.named(id.toString(), json)));
        implants.putAll(moreImplants);
        Map<AnatomicaId, NamedJson> resources = new LinkedHashMap<>(moreResources);
        resources.put(ENERGY, TestFixtures.named("ex:energy", "{\"mode\":\"pool\",\"base_max\":10}"));
        resources.put(CAPACITY, TestFixtures.named("ex:capacity",
                "{\"mode\":\"allocation\",\"base_max\":4,\"overflow_tiers\":{\"strain\":{\"above\":0}}}"));
        return AnatomicaDataPackLoader.assemble(
                TestDatapack.withBundledBody()
                        .with("anatomica/body_patches", AnatomicaId.of("ex", "body_patch"), """
                                {"parts":{"anatomica:torso":{"slots":{"a":{"category":"ex:torso_mount"},
                                                                      "b":{"category":"ex:torso_mount"}}}}}""")
                        .with("anatomica/slot_category", MOUNT, "{}")
                        .with("anatomica/implant", implants)
                        .with("anatomica/resource", resources),
                AnatomicaDataPack.builtInDefault(),
                AnatomicaDataPackLoader.Platform.BUILT_IN,
                errors::add,
                errors::add).pack();
    }

    public static BodyClock clock(long world, long play) {
        return new BodyClock() {
            @Override
            public long worldTime() {
                return world;
            }

            @Override
            public long playTime() {
                return play;
            }
        };
    }
}
