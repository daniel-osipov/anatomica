package io.github.danielosipov.anatomica.core.data;

import io.github.danielosipov.anatomica.core.body.HitboxConfig;
import io.github.danielosipov.anatomica.core.body.HoppingConfig;
import io.github.danielosipov.anatomica.core.death.DeathConfig;
import io.github.danielosipov.anatomica.core.decay.DecayConfig;
import io.github.danielosipov.anatomica.core.procedure.ProcedureConfig;
import java.util.List;

/**
 * Every single-file model config. Adding one here is all it takes to load it with last-known-good fallback, ship
 * its bundled default, and sync it to clients.
 */
public final class ModelSections {
    public static final ModelSection<HitboxConfig> HITBOX =
            new ModelSection<>("model/hitbox.json", BodySchemaJsonLoader::parseHitboxConfig);
    public static final ModelSection<HoppingConfig> HOPPING =
            new ModelSection<>("model/hopping.json", BodySchemaJsonLoader::parseHoppingConfig);
    public static final ModelSection<DecayConfig> DECAY =
            new ModelSection<>("model/decay.json", ModelConfigLoader::parseDecay);
    public static final ModelSection<ProcedureConfig> PROCEDURE =
            new ModelSection<>("model/procedure.json", ModelConfigLoader::parseProcedure);

    public static final ModelSection<RuntimeConfig> RUNTIME =
            new ModelSection<>("model/runtime.json", ModelConfigLoader::parseRuntime);
    public static final ModelSection<AbilityConfig> ABILITIES =
            new ModelSection<>("model/abilities.json", ModelConfigLoader::parseAbilities);

    public static final ModelSection<SightConfig> SIGHT =
            new ModelSection<>("model/sight.json", ModelConfigLoader::parseSight);
    public static final ModelSection<HearingConfig> HEARING =
            new ModelSection<>("model/hearing.json", ModelConfigLoader::parseHearing);
    public static final ModelSection<WarningConfig> WARNING =
            new ModelSection<>("model/warning.json", ModelConfigLoader::parseWarning);

    public static final ModelSection<PowerConfig> POWER =
            new ModelSection<>("model/power.json", ModelConfigLoader::parsePower);

    public static final ModelSection<DeathConfig> DEATH =
            new ModelSection<>("model/death.json", ModelConfigLoader::parseDeath);

    public static final ModelSection<SkinConfig> SKIN =
            new ModelSection<>("model/skin.json", ModelConfigLoader::parseSkin);

    public static final ModelSection<ViewConfig> VIEW =
            new ModelSection<>("model/view.json", ModelConfigLoader::parseView);
    public static final ModelSection<HudConfig> HUD =
            new ModelSection<>("model/hud.json", ModelConfigLoader::parseHud);

    /** In wire order. */
    public static final List<ModelSection<?>> ALL = List.of(HITBOX, HOPPING, DECAY, PROCEDURE, RUNTIME, ABILITIES,
            SIGHT, HEARING, WARNING, POWER, DEATH, SKIN, VIEW, HUD);

    private ModelSections() {}
}
