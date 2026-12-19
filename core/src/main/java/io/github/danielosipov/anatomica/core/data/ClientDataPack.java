package io.github.danielosipov.anatomica.core.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.condition.ConditionParser;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.deficit.DeficitDefinition;
import io.github.danielosipov.anatomica.core.deficit.DeficitJsonLoader;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * What a client knows of the server's data pack (Spec 15.2). Every definition travels as its merged JSON and is parsed
 * again by the same loaders, so a new definition field needs no wire format of its own. Server-only data stays behind:
 * resources, implant {@linkplain ImplantJsonLoader#SERVER_ONLY_KEYS conditions, resource uses, maturation and death
 * routing}, and the corpse config.
 *
 * <p>The projection is a flat map of entries, each one JSON document, so a transport can bound each entry on its own:
 * {@value #SCHEMA}, {@value #SLOT_CATEGORIES}, {@value #MODEL}{@code <path>}, {@value #IMPLANT}{@code <id>} and
 * {@value #DEFICIT}{@code <id>}.
 */
public final class ClientDataPack {
    public static final String SCHEMA = "schema";
    public static final String SLOT_CATEGORIES = "slot_categories";
    public static final String MODEL = "model:";
    public static final String IMPLANT = "implant:";
    public static final String DEFICIT = "deficit:";

    private ClientDataPack() {}

    /**
     * The client projection of {@code pack} (a mutable copy).
     *
     * @throws IllegalArgumentException if the pack's schema was built in code and has no source JSON
     */
    public static Map<String, JsonElement> entries(AnatomicaDataPack pack) {
        Objects.requireNonNull(pack, "pack");
        Map<String, JsonElement> entries = new LinkedHashMap<>();
        entries.put(SCHEMA, pack.schema().source().orElseThrow(() ->
                new IllegalArgumentException("Body schema has no source JSON to send")));
        JsonArray categories = new JsonArray();
        pack.slotCategories().forEach(id -> categories.add(id.toString()));
        entries.put(SLOT_CATEGORIES, categories);
        for (ModelSection<?> section : ModelSections.ALL) {
            NamedJson source = pack.models().source(section);
            JsonObject model = new JsonObject();
            model.addProperty("source", source.sourceName());
            model.add("json", source.json().deepCopy());
            entries.put(MODEL + section.path(), model);
        }
        pack.implants().forEach((id, def) -> entries.put(IMPLANT + id, ImplantJsonLoader.clientProjection(def)));
        pack.deficits().forEach((id, def) -> {
            JsonObject projected = def.rawJson().deepCopy();
            if (projected.get("effects") instanceof JsonObject effects) {
                projected.add("effects", EffectParser.withoutRequirements(effects));
            }
            entries.put(DEFICIT + id, projected);
        });
        return entries;
    }

    /**
     * Parses a client projection. The schema, slot categories and model configs must all be valid; an implant or
     * deficit rule that does not parse is dropped and reported to {@code warnings}.
     *
     * @throws DataValidationException if the schema, a model config or the slot categories are missing or invalid
     */
    public static AnatomicaDataPack fromEntries(Map<String, JsonElement> entries, Consumer<String> warnings) {
        Objects.requireNonNull(entries, "entries");
        Objects.requireNonNull(warnings, "warnings");
        JsonObject json = new JsonObject();
        entries.forEach(json::add);
        JsonFields synced = JsonFields.of("sync", json);
        BodySchema schema = BodySchemaJsonLoader.fromSource("sync:" + SCHEMA, synced.object(SCHEMA).json());
        Map<ModelSection<?>, NamedJson> models = new HashMap<>();
        for (ModelSection<?> section : ModelSections.ALL) {
            JsonFields model = synced.object(MODEL + section.path());
            models.put(section, new NamedJson(model.string("source"), model.object("json").json()));
        }
        Set<AnatomicaId> categories = synced.idSet(SLOT_CATEGORIES);

        Map<AnatomicaId, ImplantDefinition> implants = parseAll(entries, IMPLANT, warnings,
                (id, named) -> ImplantJsonLoader.parseClient(id, named, schema, categories));
        ConditionParser conditions = new ConditionParser(ConditionTypeRegistry.staticBuiltIns());
        EffectParser effects = new EffectParser(EffectTypeRegistry.builtIns(), EffectParser.Options.CLIENT,
                schema.functions().keySet(), w -> { });
        Map<AnatomicaId, DeficitDefinition> deficits = parseAll(entries, DEFICIT, warnings,
                (id, named) -> DeficitJsonLoader.parse(id, named, conditions, effects));
        return AnatomicaDataPack.of(schema, ModelConfigs.parse(models))
                .with(DatapackSections.SLOT_CATEGORIES, categories)
                .with(DatapackSections.IMPLANTS, implants)
                .with(DatapackSections.DEFICITS, deficits);
    }

    /** Parses every entry under {@code prefix}; one that does not parse is dropped and reported to {@code warnings}. */
    private static <T> Map<AnatomicaId, T> parseAll(Map<String, JsonElement> entries, String prefix,
            Consumer<String> warnings, BiFunction<AnatomicaId, NamedJson, T> parser) {
        Map<AnatomicaId, T> parsed = new LinkedHashMap<>();
        entries.forEach((key, json) -> {
            if (!key.startsWith(prefix)) {
                return;
            }
            try {
                AnatomicaId id = AnatomicaId.parse(key.substring(prefix.length()));
                if (!json.isJsonObject()) {
                    throw new DataValidationException("sync:" + key, "", "Expected JSON object");
                }
                parsed.put(id, parser.apply(id, new NamedJson("sync:" + id, json.getAsJsonObject())));
            } catch (RuntimeException ex) { // DataValidationException, or a malformed shape from a newer server
                warnings.accept("Ignoring unparsable synced " + key + ": " + ex.getMessage());
            }
        });
        return parsed;
    }
}
