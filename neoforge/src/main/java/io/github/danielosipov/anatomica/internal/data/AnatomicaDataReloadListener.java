package io.github.danielosipov.anatomica.internal.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPackLoader.LoadedDatapack;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPackLoader;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.DatapackSource;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.loadout.MobLoadoutDefinition;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.mob.MobLoadoutEvents;
import io.github.danielosipov.anatomica.internal.runtime.RequirementBridge;
import java.io.IOException;
import java.io.Reader;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.MobSpawnType;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * Feeds the JSON files of a {@link ResourceManager} into {@link AnatomicaDataPackLoader}.
 */
public final class AnatomicaDataReloadListener
        extends SimplePreparableReloadListener<LoadedDatapack> {
    /** The reloading registries: Vanilla codecs of actions and predicates of {@code requirements} need them. */
    private final HolderLookup.Provider registries;

    private AnatomicaDataReloadListener(HolderLookup.Provider registries) {
        this.registries = registries;
    }

    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new AnatomicaDataReloadListener(event.getRegistryAccess()));
    }

    @Override
    protected LoadedDatapack prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
        return AnatomicaDataPackLoader.assemble(new ResourceManagerSource(resourceManager),
                AnatomicaRuntime.body().serverDataPack(), platform(registries), AnatomicaMod.LOGGER::error,
                AnatomicaMod.LOGGER::warn);
    }

    /**
     * Server platform: mod condition and effect types, Vanilla-codec actions and predicates; external attribute and mob
     * effect IDs are optional (8.1).
     */
    static AnatomicaDataPackLoader.Platform platform(HolderLookup.Provider registries) {
        ConditionTypeRegistry conditions = ConditionTypeBridge.registry();
        return new AnatomicaDataPackLoader.Platform(
                conditions,
                EffectTypeBridge.registry(registries),
                new EffectParser.Options(
                        id -> BuiltInRegistries.ATTRIBUTE.containsKey(IdConvert.toMc(id)),
                        id -> BuiltInRegistries.MOB_EFFECT.containsKey(IdConvert.toMc(id)),
                        false,
                        conditions,
                        RequirementBridge.factory(registries)));
    }

    @Override
    protected void apply(LoadedDatapack prepared, ResourceManager resourceManager, ProfilerFiller profiler) {
        AnatomicaRuntime.body().setServerDataPack(prepared.pack());
        UnknownVariants.clear();
        prepared.pack().mobLoadouts().values().forEach(AnatomicaDataReloadListener::warnUnknownSpawnTypes);
        AnatomicaMod.LOGGER.info(
                "Loaded Anatomica data: {} functions, {} parts, {} body patches, {} slot categories, {} implants, {} implant patches, {} resources, {} deficits, {} mob loadouts, corpses {}",
                prepared.pack().schema().functions().size(),
                prepared.pack().schema().parts().size(),
                prepared.patchCount(),
                prepared.pack().slotCategories().size(),
                prepared.pack().implants().size(),
                prepared.implantPatchCount(),
                prepared.pack().resources().size(),
                prepared.pack().deficits().size(),
                prepared.pack().mobLoadouts().size(),
                prepared.pack().corpse().enabled() ? "enabled" : "disabled"
        );
    }

    /** A misspelled spawn type never matches, which is hard to notice in the game. */
    private static void warnUnknownSpawnTypes(MobLoadoutDefinition loadout) {
        Set<String> unknown = new TreeSet<>(loadout.spawnTypes());
        for (MobSpawnType type : MobSpawnType.values()) {
            unknown.remove(MobLoadoutEvents.spawnTypeName(type));
        }
        if (!unknown.isEmpty()) {
            AnatomicaMod.LOGGER.warn("Mob loadout '{}' names unknown spawn types {}", loadout.id(), unknown);
        }
    }

    record ResourceManagerSource(ResourceManager resources) implements DatapackSource {
        @Override
        public Map<AnatomicaId, NamedJson> files(String dir) {
            Map<AnatomicaId, NamedJson> out = new LinkedHashMap<>();
            sorted(resources.listResources(dir, ResourceManagerSource::isJson)).forEach(entry ->
                    read(entry.getKey(), entry.getValue()).ifPresent(json -> out.put(definitionId(dir, entry.getKey()), json)));
            return out;
        }

        @Override
        public Map<AnatomicaId, List<NamedJson>> stacks(String dir) {
            Map<AnatomicaId, List<NamedJson>> out = new LinkedHashMap<>();
            sorted(resources.listResourceStacks(dir, ResourceManagerSource::isJson)).forEach(entry ->
                    out.put(definitionId(dir, entry.getKey()), entry.getValue().stream()
                            .flatMap(resource -> read(entry.getKey(), resource).stream()).toList()));
            return out;
        }

        @Override
        public Map<String, NamedJson> perNamespace(String path) {
            Map<String, NamedJson> out = new LinkedHashMap<>();
            resources.getNamespaces().stream().sorted().forEach(ns -> file(ns, path).ifPresent(json -> out.put(ns, json)));
            return out;
        }

        @Override
        public Optional<NamedJson> file(String path) {
            return file(AnatomicaMod.MOD_ID, path);
        }

        private Optional<NamedJson> file(String namespace, String path) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(namespace, path);
            return resources.getResource(id).flatMap(resource -> read(id, resource));
        }

        private static boolean isJson(ResourceLocation id) {
            if (id.getPath().endsWith("/.json")) {
                AnatomicaMod.LOGGER.error("Skipping '{}': the file needs a name, which is its ID", id);
                return false;
            }
            return id.getPath().endsWith(".json");
        }

        private static <V> List<Map.Entry<ResourceLocation, V>> sorted(Map<ResourceLocation, V> found) {
            return found.entrySet().stream().sorted(Comparator.comparing(entry -> entry.getKey().toString())).toList();
        }

        /** {@code <ns>:<dir>/<path>.json} as {@code <ns>:<path>}. */
        private static AnatomicaId definitionId(String dir, ResourceLocation file) {
            String path = file.getPath();
            return AnatomicaId.of(file.getNamespace(), path.substring(dir.length() + 1, path.length() - ".json".length()));
        }

        private static Optional<NamedJson> read(ResourceLocation id, Resource resource) {
            try (Reader reader = resource.openAsReader()) {
                JsonElement parsed = JsonParser.parseReader(reader);
                if (!parsed.isJsonObject()) {
                    AnatomicaMod.LOGGER.error("Invalid JSON in '{}': expected root JSON object", id);
                    return Optional.empty();
                }
                return Optional.of(new NamedJson(id.toString(), parsed.getAsJsonObject()));
            } catch (IOException | RuntimeException ex) {
                AnatomicaMod.LOGGER.error("Failed reading '{}': {}", id, ex.getMessage());
                return Optional.empty();
            }
        }
    }
}
