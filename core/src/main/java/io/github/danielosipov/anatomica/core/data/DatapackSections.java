package io.github.danielosipov.anatomica.core.data;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.condition.ConditionParser;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.corpse.CorpseConfig;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.deficit.DeficitDefinition;
import io.github.danielosipov.anatomica.core.deficit.DeficitJsonLoader;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.loadout.MobLoadoutDefinition;
import io.github.danielosipov.anatomica.core.loadout.MobLoadoutJsonLoader;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceJsonLoader;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/** Every {@link DatapackSection}. To add a kind of datapack content, declare it here and list it in {@link #ALL}. */
public final class DatapackSections {
    /** IDs only; the files' content does not matter. */
    public static final DatapackSection<Set<AnatomicaId>> SLOT_CATEGORIES = new DatapackSection<>("slot_category",
            Set.of(), Set::copyOf, (source, context, fallback) -> source.files("anatomica/slot_category").keySet());

    public static final DatapackSection<Map<AnatomicaId, ResourceDefinition>> RESOURCES = DatapackSection.definitions(
            "resource", (source, context, fallback) -> ResourceJsonLoader.load(source.files("anatomica/resource"),
                    source.patches("anatomica/resource_patches"), context.effects(), context.errors()));

    /** Needs {@link #SLOT_CATEGORIES} and {@link #RESOURCES}. */
    public static final DatapackSection<Map<AnatomicaId, ImplantDefinition>> IMPLANTS = DatapackSection.definitions(
            "implant", (source, context, fallback) -> {
                ImplantJsonLoader.Result result = ImplantJsonLoader.load(source.files("anatomica/implant"),
                        source.patches("anatomica/implant_patches"), source.stacks("tags/anatomica/implant"),
                        new ImplantJsonLoader.Context(context.pack().schema(), context.pack().slotCategories(),
                                new ConditionParser(context.platform().conditionTypes()), context.effects(),
                                context.pack().resources()),
                        context.errors());
                context.implantPatchesApplied(result.patchCount());
                return result.implants();
            });

    /** Without any deficit file the previous rules stay. */
    public static final DatapackSection<Map<AnatomicaId, DeficitDefinition>> DEFICITS = DatapackSection.definitions(
            "deficit", (source, context, fallback) -> {
                Map<AnatomicaId, NamedJson> files = source.files("anatomica/deficit");
                return files.isEmpty() ? fallback : DeficitJsonLoader.load(files,
                        source.patches("anatomica/deficit_patches"),
                        new ConditionParser(ConditionTypeRegistry.staticBuiltIns()), context.effects(), context.errors());
            });

    /** Without any {@code corpse.json} the previous config stays. */
    public static final DatapackSection<CorpseConfig> CORPSE = new DatapackSection<>("corpse",
            CorpseConfig.DISABLED, UnaryOperator.identity(), (source, context, fallback) -> {
                Map<String, NamedJson> files = source.perNamespace("anatomica/corpse.json");
                return files.isEmpty() ? fallback
                        : CorpseConfig.load(files, source.patches("anatomica/corpse_patches"), fallback, context.errors());
            });

    /** Needs {@link #IMPLANTS}. */
    public static final DatapackSection<Map<AnatomicaId, MobLoadoutDefinition>> MOB_LOADOUTS =
            DatapackSection.definitions("mob_loadout", (source, context, fallback) ->
                    MobLoadoutJsonLoader.load(source.files("anatomica/mob_loadout"),
                            source.patches("anatomica/mob_loadout_patches"), context.pack().implants().keySet(),
                            context.errors(), context.warnings()));

    /** In load order: a section sees only those before it. */
    public static final List<DatapackSection<?>> ALL =
            List.of(SLOT_CATEGORIES, RESOURCES, IMPLANTS, DEFICITS, CORPSE, MOB_LOADOUTS);

    private DatapackSections() {}
}
