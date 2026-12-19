package io.github.danielosipov.anatomica.core.data;

import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Pure-Java datapack loader and assembler shared between cold boot, server reloads, and tests.
 */
public final class AnatomicaDataPackLoader {
    private static final String RESOURCE_PREFIX = "data/anatomica/";
    private static final String BODY_FILE = "anatomica/body/default.json";
    private static final String BODY_PATCHES_DIR = "anatomica/body_patches";
    private static final String FUNCTION_DIR = "anatomica/function";

    private static volatile AnatomicaDataPack cachedBuiltInDefault;

    private AnatomicaDataPackLoader() {}

    /**
     * Assembled datapack plus the number of composable body and implant patches applied.
     */
    public record LoadedDatapack(AnatomicaDataPack pack, int patchCount, int implantPatchCount) {
        public LoadedDatapack {
            Objects.requireNonNull(pack, "pack");
        }
    }

    /**
     * Code-registered types and platform registry checks the loader validates against.
     *
     * @param effectOptions attribute and mob effect existence checks
     */
    public record Platform(ConditionTypeRegistry conditionTypes, EffectTypeRegistry effectTypes,
            EffectParser.Options effectOptions) {
        public static final Platform BUILT_IN = new Platform(ConditionTypeRegistry.builtIns(),
                EffectTypeRegistry.builtIns(), EffectParser.Options.ACCEPT_ALL);

        public Platform {
            Objects.requireNonNull(conditionTypes, "conditionTypes");
            Objects.requireNonNull(effectTypes, "effectTypes");
            Objects.requireNonNull(effectOptions, "effectOptions");
        }
    }

    /**
     * Returns the lazily cached built-in datapack parsed from shipped {@code data/anatomica/} JSONs.
     */
    public static AnatomicaDataPack builtInDefault() {
        AnatomicaDataPack current = cachedBuiltInDefault;
        if (current == null) {
            synchronized (AnatomicaDataPackLoader.class) {
                current = cachedBuiltInDefault;
                if (current == null) {
                    current = loadBundledDefault();
                    cachedBuiltInDefault = current;
                }
            }
        }
        return current;
    }

    /**
     * Same as {@link #assemble(DatapackSource, AnatomicaDataPack, ConditionTypeRegistry, Consumer)}
     * with only the built-in condition types.
     */
    public static LoadedDatapack assemble(
            DatapackSource source,
            AnatomicaDataPack fallback,
            Consumer<String> errorLogger
    ) {
        return assemble(source, fallback, ConditionTypeRegistry.builtIns(), errorLogger);
    }

    /**
     * Same as {@link #assemble(DatapackSource, AnatomicaDataPack, Platform, Consumer, Consumer)} with built-in
     * effect types, every attribute accepted, and warnings reported as errors.
     */
    public static LoadedDatapack assemble(
            DatapackSource source,
            AnatomicaDataPack fallback,
            ConditionTypeRegistry conditionTypes,
            Consumer<String> errorLogger
    ) {
        return assemble(source, fallback, new Platform(conditionTypes, EffectTypeRegistry.builtIns(),
                EffectParser.Options.ACCEPT_ALL), errorLogger, errorLogger);
    }

    /**
     * Parses a datapack with composable patches and per-section last-known-good fallback: the body schema, then the
     * model configs, then the {@link DatapackSections} in their order. Invalid definitions are skipped.
     *
     * @param warningLogger receives skipped optional entries (for example unregistered external attributes)
     */
    public static LoadedDatapack assemble(
            DatapackSource source,
            AnatomicaDataPack fallback,
            Platform platform,
            Consumer<String> errorLogger,
            Consumer<String> warningLogger
    ) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(platform, "platform");
        Objects.requireNonNull(fallback, "fallback");
        Objects.requireNonNull(errorLogger, "errorLogger");
        Objects.requireNonNull(warningLogger, "warningLogger");

        BodySchema schema = fallback.schema();
        Optional<NamedJson> baseBody = source.file(BODY_FILE);
        List<NamedJson> bodyPatches = source.patches(BODY_PATCHES_DIR);
        if (baseBody.isPresent()) {
            try {
                schema = BodySchemaJsonLoader.loadBodySchema(source.files(FUNCTION_DIR), baseBody.get(), bodyPatches);
                warnWithoutIntegument(schema, baseBody.get(), warningLogger);
            } catch (DataValidationException ex) {
                errorLogger.accept("Failed loading Anatomica body schema; keeping fallback: " + ex.getMessage());
            }
        } else {
            errorLogger.accept("Missing anatomica:anatomica/body/default.json; keeping previous body schema");
        }
        ModelConfigs models = ModelConfigs.load(modelFiles(source), fallback.models(), errorLogger);

        DatapackContext context = loadSections(source, AnatomicaDataPack.of(schema, models), fallback, platform,
                errorLogger, warningLogger);
        return new LoadedDatapack(context.pack(), bodyPatches.size(), context.implantPatchCount());
    }

    private static DatapackContext loadSections(DatapackSource source, AnatomicaDataPack base,
            AnatomicaDataPack fallback, Platform platform, Consumer<String> errors, Consumer<String> warnings) {
        DatapackContext context = new DatapackContext(base, platform, errors, warnings);
        DatapackSections.ALL.forEach(section -> context.load(section, source, fallback));
        return context;
    }

    private static Map<ModelSection<?>, NamedJson> modelFiles(DatapackSource source) {
        Map<ModelSection<?>, NamedJson> models = new LinkedHashMap<>();
        ModelSections.ALL.forEach(section -> source.file(section.path()).ifPresent(json -> models.put(section, json)));
        return models;
    }

    /** Packs that replace the whole body file from before removable skin would leave every player skinless (Spec 9.13). */
    private static void warnWithoutIntegument(BodySchema schema, NamedJson body, Consumer<String> warningLogger) {
        if (schema.parts().values().stream().noneMatch(part -> part.defaultFunctions().contains(CoreIds.INTEGUMENT))) {
            warningLogger.accept("No body part in '" + body.sourceName() + "' provides '" + CoreIds.INTEGUMENT
                    + "': every player counts as skinless and takes more damage. Add it to the default_functions of '"
                    + CoreIds.SKIN + "'");
        }
    }

    /** The shipped files have no fallback, so any problem is fatal. */
    private static AnatomicaDataPack loadBundledDefault() {
        DatapackSource source = new BundledSource();
        List<String> errors = new ArrayList<>();
        AnatomicaDataPack pack;
        try {
            AnatomicaDataPack base = AnatomicaDataPack.of(
                    BodySchemaJsonLoader.loadBodySchema(source.files(FUNCTION_DIR),
                            source.file(BODY_FILE).orElseThrow(), List.of()),
                    ModelConfigs.parse(modelFiles(source)));
            pack = loadSections(source, base, base, Platform.BUILT_IN, errors::add, errors::add).pack();
        } catch (DataValidationException ex) {
            throw new IllegalStateException("Bundled Anatomica default datapack is invalid: " + ex.getMessage(), ex);
        }
        if (!errors.isEmpty()) {
            throw new IllegalStateException("Bundled Anatomica default datapack is invalid: " + errors);
        }
        return pack;
    }

    /** The library's shipped files on the classpath, where directories cannot be listed. */
    private static final class BundledSource implements DatapackSource {
        private static final Map<String, List<AnatomicaId>> DIRECTORIES = Map.of(
                FUNCTION_DIR, CoreIds.DEFAULT_FUNCTION_IDS,
                "anatomica/deficit", CoreIds.DEFAULT_DEFICIT_IDS);

        @Override
        public Map<AnatomicaId, NamedJson> files(String dir) {
            Map<AnatomicaId, NamedJson> out = new LinkedHashMap<>();
            DIRECTORIES.getOrDefault(dir, List.of()).forEach(id ->
                    out.put(id, readBundledJson(RESOURCE_PREFIX + dir + "/" + id.path() + ".json")));
            return out;
        }

        @Override
        public Map<AnatomicaId, List<NamedJson>> stacks(String dir) {
            return Map.of();
        }

        @Override
        public Map<String, NamedJson> perNamespace(String path) {
            return Map.of(CoreIds.NAMESPACE, readBundledJson(RESOURCE_PREFIX + path));
        }

        @Override
        public Optional<NamedJson> file(String path) {
            return Optional.of(readBundledJson(RESOURCE_PREFIX + path));
        }
    }

    private static NamedJson readBundledJson(String classpathPath) {
        ClassLoader cl = AnatomicaDataPackLoader.class.getClassLoader();
        try (InputStream stream = cl.getResourceAsStream(classpathPath)) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled resource: " + classpathPath);
            }
            try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                JsonElement el = JsonParser.parseReader(reader);
                if (!el.isJsonObject()) {
                    throw new IllegalStateException("Expected JSON object in bundled resource: " + classpathPath);
                }
                return new NamedJson(classpathPath, el.getAsJsonObject());
            }
        } catch (IOException | RuntimeException ex) {
            if (ex instanceof IllegalStateException ise) {
                throw ise;
            }
            throw new IllegalStateException("Failed reading bundled resource '" + classpathPath + "': " + ex.getMessage(), ex);
        }
    }
}
