package io.github.danielosipov.anatomica.core.data;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.PartKind;
import io.github.danielosipov.anatomica.core.condition.ConditionParser;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.death.DeathConfig;
import io.github.danielosipov.anatomica.core.decay.DecayConfig;
import io.github.danielosipov.anatomica.core.procedure.ProcedureConfig;
import io.github.danielosipov.anatomica.core.procedure.TotemMode;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Parses the single-file configs under {@code model/} that {@link ModelSections} lists.
 */
public final class ModelConfigLoader {
    public static final int SCHEMA_VERSION = 1;

    private ModelConfigLoader() {}

    public static DecayConfig parseDecay(String source, JsonObject json) {
        JsonFields f = fields(source, json);
        JsonFields kindTicks = f.objectOrEmpty("kind_ticks");
        Map<PartKind, Long> kinds = new LinkedHashMap<>();
        kindTicks.json().keySet().forEach(key ->
                kinds.put(kindTicks.check(key, () -> PartKind.fromWire(key)), kindTicks.positiveLong(key)));
        JsonFields partTicks = f.objectOrEmpty("part_ticks");
        Map<AnatomicaId, Long> parts = new LinkedHashMap<>();
        partTicks.json().keySet().forEach(key ->
                parts.put(JsonFields.parseId(source, partTicks.path(key), key), partTicks.positiveLong(key)));
        JsonFields cooling = f.objectOrEmpty("cooling_presets");
        Map<String, Double> presets = new LinkedHashMap<>();
        cooling.json().keySet().forEach(key -> presets.put(key, cooling.nonNegative(key)));

        return new DecayConfig(
                f.positiveLong("default_ticks"),
                kinds,
                parts,
                f.positiveLong("biological_implant_ticks"),
                f.id("decay_result"),
                f.positiveInt("sweep_interval_ticks"),
                presets);
    }

    public static ProcedureConfig parseProcedure(String source, JsonObject json) {
        JsonFields f = fields(source, json);
        return new ProcedureConfig(f.choice("default_totem_mode", TotemMode::fromWire), f.positiveLong("vital_grace_ticks"));
    }

    public static RuntimeConfig parseRuntime(String source, JsonObject json) {
        JsonFields f = fields(source, json);
        int poll = f.positiveInt("poll_interval_ticks");
        int duration = f.positiveInt("mob_effect_duration_ticks");
        int refresh = f.positiveInt("mob_effect_refresh_below_ticks");
        if (refresh >= duration) {
            throw f.error("mob_effect_refresh_below_ticks", "Must be < mob_effect_duration_ticks (" + duration + ")");
        }
        return new RuntimeConfig(poll, duration, refresh);
    }

    public static AbilityConfig parseAbilities(String source, JsonObject json) {
        JsonFields f = fields(source, json);
        return new AbilityConfig(
                f.positiveInt("double_sneak_window_ticks"),
                f.positiveInt("min_activation_interval_ticks"));
    }

    public static PowerConfig parsePower(String source, JsonObject json) {
        JsonFields f = fields(source, json);
        return new PowerConfig(f.positiveFraction("default_restart_above"), f.positiveInt("max_catch_up_steps"));
    }

    public static DeathConfig parseDeath(String source, JsonObject json) {
        JsonFields f = fields(source, json);
        return new DeathConfig(f.choice("keep_implants", DeathConfig.KeepImplants::fromWire));
    }

    public static SightConfig parseSight(String source, JsonObject json) {
        JsonFields f = fields(source, json);
        return new SightConfig(f.positiveFraction("coverage"), f.fraction("soft_edge"));
    }

    public static HearingConfig parseHearing(String source, JsonObject json) {
        JsonFields f = fields(source, json);
        return new HearingConfig(f.fraction("one_sided_volume"),
                f.fraction("mono_volume"));
    }

    public static WarningConfig parseWarning(String source, JsonObject json) {
        JsonFields f = fields(source, json);
        return new WarningConfig(f.positiveInt("vignette_pulse_ticks"), f.positiveFraction("vignette_max_alpha"),
                f.integer("vignette_color", 0, 0xFFFFFF));
    }

    public static SkinConfig parseSkin(String source, JsonObject json) {
        JsonFields f = fields(source, json);
        return new SkinConfig(f.nonNegative("damage_scale"),
                f.idOrTagList("damage_types", false),
                f.idOrTagList("except_damage_types", false));
    }

    public static ViewConfig parseView(String source, JsonObject json) {
        JsonFields f = fields(source, json);
        double min = f.positive("fov_min");
        double max = f.positive("fov_max");
        if (max < min) {
            throw f.error("fov_max", "Must be >= fov_min (" + min + ")");
        }
        return new ViewConfig(min, max,
                f.positiveInt("zoom_transition_ticks"),
                f.fraction("vignette_coverage"),
                f.fraction("vignette_alpha"));
    }

    public static HudConfig parseHud(String source, JsonObject json) {
        JsonFields f = fields(source, json);
        return new HudConfig(f.raw("visible_when").map(condition ->
                        new ConditionParser(ConditionTypeRegistry.staticBuiltIns()).parse(source, "visible_when", condition)),
                f.positiveInt("notification_ticks"),
                f.positiveInt("max_notifications"));
    }

    private static JsonFields fields(String source, JsonObject json) {
        JsonFields f = JsonFields.of(source, json);
        f.requireSchemaVersion(SCHEMA_VERSION);
        return f;
    }
}
