package io.github.danielosipov.anatomica.core.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonPrimitive;
import io.github.danielosipov.anatomica.core.ability.AbilityDefinition;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectSet;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import io.github.danielosipov.anatomica.core.hud.HudItem;
import io.github.danielosipov.anatomica.core.implant.ImplantTagFiles;
import io.github.danielosipov.anatomica.core.maturation.MaturationDefinition;
import io.github.danielosipov.anatomica.core.resource.ImplantResourceUse;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import io.github.danielosipov.anatomica.core.time.ClockKind;
import java.util.ArrayList;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.body.SlotDefinition;
import io.github.danielosipov.anatomica.core.condition.ConditionParser;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.death.DeathRouting;
import io.github.danielosipov.anatomica.core.death.OnDeath;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.implant.ArmModel;
import io.github.danielosipov.anatomica.core.implant.CuboidSpec;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.implant.ImplantVisual;
import io.github.danielosipov.anatomica.core.implant.Upkeep;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Loads {@code anatomica/implant/} definitions and applies targeted {@code anatomica/implant_patches/}
 * (Spec 14.5). Each invalid implant or patch is reported and skipped; the rest still load.
 */
public final class ImplantJsonLoader {
    public static final int SCHEMA_VERSION = 1;
    public static final AnatomicaId PROVIDES_FUNCTION = CoreIds.id("provides_function");
    private static final String TAGS = "tags";
    private static final String ITEMS = "items";
    private static final String VARIANTS = "variants";
    /** Variant IDs are stored on items and in bodies, so they use resource-location path characters. */
    private static final Pattern VARIANT_ID = Pattern.compile("[a-z0-9_.-]+");

    private ImplantJsonLoader() {}

    /**
     * Loaded implants plus the number of patches applied.
     */
    public record Result(Map<AnatomicaId, ImplantDefinition> implants, int patchCount) {
        public Result {
            implants = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(implants));
        }
    }

    /**
     * What implants are validated against.
     *
     * @param effects parser for {@code effects}
     * @param resources defined resources, for {@code resources} and ability costs
     */
    public record Context(BodySchema schema, Set<AnatomicaId> slotCategories, ConditionParser conditions,
            EffectParser effects, Map<AnatomicaId, ResourceDefinition> resources) {
        public Context {
            Objects.requireNonNull(schema, "schema");
            Objects.requireNonNull(conditions, "conditions");
            Objects.requireNonNull(effects, "effects");
            slotCategories = Set.copyOf(slotCategories);
            resources = Map.copyOf(resources);
        }
    }

    /** Loads with built-in effect types, every attribute and mob effect accepted, and no resources. */
    public static Result load(
            Map<AnatomicaId, NamedJson> implantFiles,
            List<NamedJson> patches,
            BodySchema schema,
            Set<AnatomicaId> slotCategories,
            ConditionParser conditions,
            Consumer<String> errors
    ) {
        EffectParser effects = new EffectParser(EffectTypeRegistry.builtIns(), EffectParser.Options.ACCEPT_ALL,
                schema.functions().keySet(), errors);
        return load(implantFiles, patches, new Context(schema, slotCategories, conditions, effects, Map.of()), errors);
    }

    /** Loads without implant tag files. */
    public static Result load(
            Map<AnatomicaId, NamedJson> implantFiles,
            List<NamedJson> patches,
            Context context,
            Consumer<String> errors
    ) {
        return load(implantFiles, patches, Map.of(), context, errors);
    }

    /**
     * @param tagFiles implant tag files per tag, lowest priority pack first (Spec 5.2)
     */
    public static Result load(
            Map<AnatomicaId, NamedJson> implantFiles,
            List<NamedJson> patches,
            Map<AnatomicaId, List<NamedJson>> tagFiles,
            Context context,
            Consumer<String> errors
    ) {
        Objects.requireNonNull(implantFiles, "implantFiles");
        Objects.requireNonNull(patches, "patches");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(errors, "errors");

        Map<AnatomicaId, NamedJson> files = new LinkedHashMap<>();
        implantFiles.forEach((id, named) -> files.put(id, withVariantLists(named, false)));
        TargetedPatches.Result patched = TargetedPatches.apply(files,
                patches.stream().map(patch -> withVariantLists(patch, true)).toList(), "implant", errors);
        Map<AnatomicaId, Set<AnatomicaId>> fileTags =
                ImplantTagFiles.resolve(tagFiles, inlineTags(patched.merged()), errors);
        Map<AnatomicaId, ImplantDefinition> out = new LinkedHashMap<>();
        for (Map.Entry<AnatomicaId, NamedJson> entry : patched.merged().entrySet()) {
            try {
                out.put(entry.getKey(), parseWithVariants(entry.getKey(), entry.getValue(),
                        fileTags.getOrDefault(entry.getKey(), Set.of()), context, true, errors));
            } catch (DataValidationException ex) {
                errors.accept("Skipping implant '" + entry.getKey() + "': " + ex.getMessage());
            }
        }
        out.values().forEach(def -> warnSelfSupplied(def, out.values(), context.resources(), errors));
        return new Result(out, patched.applied());
    }

    /**
     * Wraps each variant's patch in a list, so that {@code implant_patches/} append theirs instead of being merged into
     * it: a removal or list operation in a variant is about the implant, not about the variant's own patch.
     */
    private static NamedJson withVariantLists(NamedJson named, boolean append) {
        if (!(named.json().get(VARIANTS) instanceof JsonObject variants)) {
            return named;
        }
        JsonObject lists = new JsonObject();
        variants.entrySet().forEach(entry -> {
            if (entry.getValue().isJsonNull()) {
                lists.add(entry.getKey(), entry.getValue());
                return;
            }
            JsonArray list = new JsonArray();
            list.add(entry.getValue().deepCopy());
            JsonObject add = new JsonObject();
            add.add(ComposableJsonMerge.OP_ADD, list);
            lists.add(entry.getKey(), append ? add : list);
        });
        JsonObject json = named.json().deepCopy();
        json.add(VARIANTS, lists);
        return new NamedJson(named.sourceName(), json);
    }

    /**
     * Reports upkeep on a pool whose whole max comes from the implant itself: once unpowered, the max is 0 and it can
     * never start again.
     */
    private static void warnSelfSupplied(ImplantDefinition def, Collection<ImplantDefinition> all,
            Map<AnatomicaId, ResourceDefinition> resources, Consumer<String> errors) {
        if (def.upkeep().isEmpty()) {
            return;
        }
        AnatomicaId pool = def.upkeep().get().resource();
        ResourceDefinition resource = resources.get(pool);
        if (resource == null || resource.baseMax() > 0.0 || resource.maxAttribute().isPresent()) {
            return;
        }
        boolean others = all.stream().filter(d -> !d.id().equals(def.id()))
                .anyMatch(d -> d.resourceUses().containsKey(pool) && d.resourceUses().get(pool).maxBonus() > 0.0);
        if (!others) {
            errors.accept("Implant '" + def.id() + "' draws upkeep from '" + pool
                    + "', but no other implant gives that pool a max; it can never start again once unpowered");
        }
    }

    /** The inline tags of every definition; those of a malformed one are reported when it is parsed. */
    private static Map<AnatomicaId, Set<AnatomicaId>> inlineTags(Map<AnatomicaId, NamedJson> definitions) {
        Map<AnatomicaId, Set<AnatomicaId>> out = new LinkedHashMap<>();
        definitions.forEach((id, named) -> {
            try {
                out.put(id, JsonFields.of(named).idSet(TAGS));
            } catch (DataValidationException ex) {
                out.put(id, Set.of());
            }
        });
        return out;
    }

    /**
     * The definition of {@code id} with {@code fileTags} added to its own and every valid variant resolved: the merged
     * definition plus the variant's patch, or its list of patches in order (Spec 5.1). An invalid variant is reported
     * and dropped alone, also from the raw JSON, which holds one resulting patch per variant.
     */
    private static ImplantDefinition parseWithVariants(AnatomicaId id, NamedJson named, Set<AnatomicaId> fileTags,
            Context context, boolean checkCosts, Consumer<String> errors) {
        JsonObject json = named.json().deepCopy();
        JsonElement patches = json.remove(VARIANTS);
        ImplantDefinition base = parse(id, new NamedJson(named.sourceName(), withTags(json, fileTags)), context, checkCosts);
        if (patches == null || patches.isJsonNull()) {
            return base;
        }
        if (!patches.isJsonObject()) {
            throw new DataValidationException(named.sourceName(), VARIANTS, "Expected JSON object keyed by variant ID");
        }
        Map<String, ImplantDefinition> variants = new LinkedHashMap<>();
        JsonObject kept = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : patches.getAsJsonObject().entrySet()) {
            String field = VARIANTS + "." + entry.getKey();
            try {
                JsonObject merged = json;
                for (JsonObject patch : variantPatches(named.sourceName(), field, entry)) {
                    try {
                        merged = ComposableJsonMerge.merge(merged, patch);
                    } catch (IllegalArgumentException ex) {
                        throw new DataValidationException(named.sourceName(), field, ex.getMessage());
                    }
                }
                merged = withTags(merged, fileTags);
                ImplantDefinition variant = parse(id, new NamedJson(named.sourceName() + "/" + field, merged), context,
                        checkCosts);
                if (variant.kind() != base.kind() || !variant.targets().equals(base.targets())
                        || !variant.slotCategories().equals(base.slotCategories())) {
                    throw new DataValidationException(named.sourceName(), field,
                            "A variant cannot change kind, targets or slot_categories");
                }
                variants.put(entry.getKey(), variant);
                kept.add(entry.getKey(), ComposableJsonMerge.diff(base.rawJson(), merged));
            } catch (DataValidationException ex) {
                errors.accept("Skipping variant '" + entry.getKey() + "' of implant '" + id + "': " + ex.getMessage());
            }
        }
        JsonObject raw = base.rawJson().deepCopy();
        raw.add(VARIANTS, kept);
        return base.withVariants(variants, raw);
    }

    private static List<JsonObject> variantPatches(String src, String field, Map.Entry<String, JsonElement> entry) {
        if (!VARIANT_ID.matcher(entry.getKey()).matches()) {
            throw new DataValidationException(src, field, "Variant IDs may only use a-z, 0-9, '_', '.' and '-'");
        }
        List<JsonElement> raw = entry.getValue() instanceof JsonArray list ? list.asList() : List.of(entry.getValue());
        List<JsonObject> out = new ArrayList<>();
        for (JsonElement el : raw) {
            if (!(el instanceof JsonObject patch)) {
                throw new DataValidationException(src, field, "Expected a JSON object that patches the implant");
            }
            for (String key : List.of(VARIANTS, ITEMS)) {
                if (patch.has(key)) {
                    throw new DataValidationException(src, field + "." + key, "A variant cannot set '" + key + "'");
                }
            }
            out.add(patch);
        }
        return out;
    }

    /** Adds {@code tags} to the {@code tags} list of {@code json} (a malformed list is left for the parser to report). */
    private static JsonObject withTags(JsonObject json, Set<AnatomicaId> tags) {
        if (tags.isEmpty() || (json.has(TAGS) && !json.get(TAGS).isJsonArray())) {
            return json;
        }
        JsonObject out = json.deepCopy();
        JsonArray list = json.has(TAGS) ? out.getAsJsonArray(TAGS) : new JsonArray();
        for (AnatomicaId tag : tags) {
            JsonPrimitive value = new JsonPrimitive(tag.toString());
            if (!list.contains(value)) {
                list.add(value);
            }
        }
        out.add(TAGS, list);
        return out;
    }

    /** Keys only the server reads; the client projection of an implant leaves them out. */
    public static final Set<String> SERVER_ONLY_KEYS = Set.of("conditions", "resources", "maturation", "on_death",
            "upkeep");

    /**
     * The client projection of {@code def}: its merged JSON without {@linkplain #SERVER_ONLY_KEYS server-only keys}
     * (conditions may use custom types the client does not know).
     */
    public static JsonObject clientProjection(ImplantDefinition def) {
        JsonObject projected = def.rawJson().deepCopy();
        removeServerOnly(projected);
        if (projected.get(VARIANTS) instanceof JsonObject variants) {
            variants.entrySet().forEach(variant -> removeServerOnly(variant.getValue().getAsJsonObject()));
        }
        return projected;
    }

    private static void removeServerOnly(JsonObject json) {
        SERVER_ONLY_KEYS.forEach(json::remove);
        if (json.get("effects") instanceof JsonObject effects) {
            json.add("effects", EffectParser.withoutRequirements(effects));
        }
    }

    /**
     * Parses a {@linkplain #clientProjection client projection} against the synced schema and slot categories. Effects
     * parse leniently with the built-in types (custom actions stay opaque); ability costs are kept but not checked,
     * as resources stay on the server.
     */
    public static ImplantDefinition parseClient(AnatomicaId id, NamedJson projected, BodySchema schema,
            Set<AnatomicaId> slotCategories) {
        EffectParser effects = new EffectParser(EffectTypeRegistry.builtIns(), EffectParser.Options.CLIENT,
                schema.functions().keySet(), w -> { });
        return parseWithVariants(id, projected, Set.of(), new Context(schema, slotCategories,
                new ConditionParser(ConditionTypeRegistry.staticBuiltIns()), effects, Map.of()), false, w -> { });
    }

    private static ImplantDefinition parse(AnatomicaId id, NamedJson named, Context context, boolean checkCosts) {
        BodySchema schema = context.schema();
        Set<AnatomicaId> knownCategories = context.slotCategories();
        ConditionParser conditions = context.conditions();
        JsonFields f = JsonFields.of(named);
        f.requireSchemaVersion(SCHEMA_VERSION);

        ImplantKind kind = f.choice("kind", ImplantKind::fromWire);
        Set<AnatomicaId> targets = f.idSet("targets");
        if (kind == ImplantKind.REPLACEMENT && targets.isEmpty()) {
            throw f.error("targets", "A replacement needs at least one target part");
        }
        if (kind == ImplantKind.EXTENSION && !targets.isEmpty()) {
            throw f.error("targets", "Extensions occupy slots and take no targets");
        }
        for (AnatomicaId target : targets) {
            Optional<PartDefinition> part = schema.part(target);
            if (part.isEmpty() || !part.get().replaceable()) {
                throw f.error("targets", "Part '" + target + "' is unknown or not replaceable");
            }
        }

        Set<AnatomicaId> categories = f.idSet("slot_categories");
        categories.forEach(category -> requireCategory(f, "slot_categories", category, knownCategories));

        Map<String, SlotDefinition> provided = new LinkedHashMap<>();
        f.objects("provided_slots").forEach((slotId, slot) -> {
            Optional<AnatomicaId> category = slot.optionalId("category");
            category.ifPresent(known -> requireCategory(slot, "category", known, knownCategories));
            provided.put(slotId, f.check("provided_slots." + slotId, () -> new SlotDefinition(slotId, category)));
        });

        JsonObject effects = f.objectOrEmpty("effects").json();
        EffectSet effectSet = context.effects().parseImplantEffects(f.source(), id, effects).withStacking(
                f.choice("stacking", EffectSet.Stacking.EACH, EffectSet.Stacking.values(), EffectSet.Stacking::wireName));
        for (AbilityDefinition ability : checkCosts ? effectSet.abilities().values() : List.<AbilityDefinition>of()) {
            for (AnatomicaId resource : ability.costs().keySet()) {
                if (!(context.resources().get(resource) instanceof ResourceDefinition.Pool)) {
                    throw f.error("effects." + ability.id().path() + ".costs." + resource,
                            "Ability costs must name a defined pool resource");
                }
            }
        }

        return ImplantDefinition.builder(id, kind)
                .targets(targets)
                .slotCategories(categories)
                .tags(f.idSet(TAGS))
                .condition(f.raw("conditions").map(el -> conditions.parse(f.source(), "conditions", el)))
                .providedSlots(provided)
                .inheritFunctions(f.bool("inherit_functions", true))
                .providedFunctions(effectSet.providedFunctions())
                .effects(effects)
                .customModelData(f.optionalInteger("custom_model_data"))
                .rawJson(f.json())
                .effectSet(effectSet)
                .resourceUses(resourceUses(f, context.resources()))
                .maturation(maturation(f))
                .onDeath(onDeath(f.objectOrEmpty("on_death")))
                .items(items(f))
                .item(f.optionalId("item"))
                .attachOnUse(f.bool("attach_on_use", false))
                .upkeep(upkeep(f, context.resources()))
                .hud(hud(f, id, effectSet, context.resources(), checkCosts))
                .visual(f.optionalObject("visual").map(visual -> visual(visual, kind, targets, schema)))
                .build();
    }

    private static List<String> items(JsonFields f) {
        f.list(ITEMS); // unlike other ID lists, a single string is an error
        return f.idOrTagList(ITEMS, false);
    }

    /** @param checkResources false on a client, which does not know the resources */
    private static Map<String, HudItem> hud(JsonFields f, AnatomicaId id, EffectSet effects,
            Map<AnatomicaId, ResourceDefinition> resources, boolean checkResources) {
        Map<String, HudItem> out = new LinkedHashMap<>();
        f.objects("hud").forEach((key, item) -> {
            String type = item.string("type", "");
            switch (type) {
                case "resource" -> {
                    AnatomicaId resource = item.id("resource");
                    if (checkResources && !resources.containsKey(resource)) {
                        throw item.error("resource", "Unknown resource '" + resource + "'");
                    }
                    out.put(key, new HudItem.Resource(resource));
                }
                case "toggle", "cooldown" -> {
                    String ability = item.string("ability", "");
                    boolean fits = effects.blocks().get(ability) instanceof EffectBlock.ActiveAbility block
                            && (type.equals("toggle") ? block.ability().isToggle() : block.ability().cooldownTicks() > 0);
                    if (!fits) {
                        throw item.error("ability", type.equals("toggle")
                                ? "Expected the effect key of a toggle ability of this implant"
                                : "Expected the effect key of an ability of this implant with a cooldown");
                    }
                    out.put(key, new HudItem.Ability(AnatomicaId.of(id.namespace(), ability)));
                }
                default -> throw item.error("type", "Expected \"resource\", \"toggle\" or \"cooldown\"");
            }
        });
        return out;
    }

    private static ImplantVisual visual(JsonFields f, ImplantKind kind, Set<AnatomicaId> targets, BodySchema schema) {
        Optional<AnatomicaId> texture = f.optionalId("texture");
        if (texture.isPresent()) {
            boolean visibleLimbsOnly = kind == ImplantKind.REPLACEMENT && targets.stream()
                    .allMatch(t -> schema.part(t).map(PartDefinition::visible).orElse(false));
            if (!visibleLimbsOnly) {
                throw f.error("texture", "A skin-format texture needs a replacement whose targets are all visible limbs");
            }
        }
        Map<String, CuboidSpec> cuboids = new LinkedHashMap<>();
        f.objects("cuboids").forEach((id, cuboid) -> cuboids.put(id, cuboid(id, cuboid)));
        return new ImplantVisual(texture, f.choice("arm_model", ArmModel.WEARER, ArmModel::fromWire),
                f.bool("outer_layer", true), cuboids);
    }

    private static CuboidSpec cuboid(String id, JsonFields f) {
        CuboidSpec.Vec3 from = vec3(f, "from");
        CuboidSpec.Vec3 size = vec3(f, "size");
        if (size.x() <= 0f || size.y() <= 0f || size.z() <= 0f) {
            throw f.error("size", "Expected numbers greater than 0");
        }
        int[] uv = f.has("uv") ? f.intPair("uv", 0) : new int[] {0, 0};
        int[] textureSize = f.intPair("texture_size", 1);
        return new CuboidSpec(id, from, size, uv[0], uv[1], f.id("texture"), textureSize[0], textureSize[1],
                f.has("pivot") ? vec3(f, "pivot") : CuboidSpec.Vec3.ZERO,
                f.has("rotation") ? vec3(f, "rotation") : CuboidSpec.Vec3.ZERO,
                f.has("inflate") ? f.floatNumber("inflate") : 0f, f.bool("center", false),
                f.bool("mirror", false));
    }

    private static CuboidSpec.Vec3 vec3(JsonFields f, String key) {
        float[] v = f.floatVec3(key);
        return new CuboidSpec.Vec3(v[0], v[1], v[2]);
    }

    private static OnDeath onDeath(JsonFields f) {
        OnDeath.Entry noKeepInventory = routing(f, "no_keep_inventory", OnDeath.DEFAULT.noKeepInventory());
        return new OnDeath(routing(f, "keep_inventory", OnDeath.DEFAULT.keepInventory()), noKeepInventory,
                routing(f, "mob", noKeepInventory));
    }

    /** A route, or {@code {"route": …, "chance": …}}. */
    private static OnDeath.Entry routing(JsonFields f, String key, OnDeath.Entry fallback) {
        if (!f.has(key)) {
            return fallback;
        }
        boolean object = f.json().get(key).isJsonObject();
        DeathRouting route = object ? f.object(key).choice("route", DeathRouting::fromWire)
                : f.choice(key, DeathRouting::fromWire);
        double chance = object ? f.object(key).nonNegative("chance", 1.0) : 1.0;
        return f.check(key, () -> new OnDeath.Entry(route, chance));
    }

    private static Map<AnatomicaId, ImplantResourceUse> resourceUses(JsonFields f,
            Map<AnatomicaId, ResourceDefinition> resources) {
        Map<AnatomicaId, ImplantResourceUse> out = new LinkedHashMap<>();
        f.objects("resources").forEach((id, use) -> {
            AnatomicaId resource = JsonFields.parseId(f.source(), use.path(), id);
            ResourceDefinition def = resources.get(resource);
            if (def == null) {
                throw use.error("Unknown resource '" + resource + "'");
            }
            ImplantResourceUse parsed = new ImplantResourceUse(use.nonNegative("cost", 0.0),
                    use.nonNegative("max_bonus", 0.0), use.nonNegative("drain_per_tick", 0.0),
                    use.nonNegative("regen_per_tick", 0.0));
            if (def instanceof ResourceDefinition.Allocation && (parsed.drainPerTick() > 0 || parsed.regenPerTick() > 0)) {
                throw use.error("Allocations take only cost and max_bonus");
            }
            if (def instanceof ResourceDefinition.Pool && parsed.cost() > 0) {
                throw use.error("Pools take max_bonus, drain_per_tick and regen_per_tick");
            }
            out.put(resource, parsed);
        });
        return out;
    }

    private static Optional<Upkeep> upkeep(JsonFields f, Map<AnatomicaId, ResourceDefinition> resources) {
        JsonFields upkeep = f.objectOrEmpty("upkeep");
        if (upkeep.json().isEmpty()) {
            return Optional.empty();
        }
        AnatomicaId resource = upkeep.id("resource");
        if (!(resources.get(resource) instanceof ResourceDefinition.Pool)) {
            throw upkeep.error("resource", "Upkeep must name a defined pool resource, was '" + resource + "'");
        }
        return Optional.of(f.check("upkeep", () -> new Upkeep(resource, upkeep.nonNegative("per_tick", 0.0),
                upkeep.optionalInteger("priority").orElse(0),
                upkeep.has("restart_above") ? OptionalDouble.of(upkeep.nonNegative("restart_above"))
                        : OptionalDouble.empty())));
    }

    private static Map<String, MaturationDefinition> maturation(JsonFields f) {
        Map<String, MaturationDefinition> out = new LinkedHashMap<>();
        f.objects("maturation").forEach((counter, m) -> {
            ClockKind clock = m.choice("clock", ClockKind::fromWire);
            long duration = m.positiveLong("duration");
            List<Long> stages = m.positiveLongList("stages");
            Optional<MaturationDefinition.Extract> extract = m.optionalObject("extract").map(ImplantJsonLoader::extract);
            out.put(counter, f.check("maturation." + counter, () ->
                    new MaturationDefinition(clock, duration, stages, extract)));
        });
        return out;
    }

    private static MaturationDefinition.Extract extract(JsonFields f) {
        MaturationDefinition.Output output;
        if (f.has("implant")) {
            output = new MaturationDefinition.Output.Implant(f.id("implant"));
        } else if (f.has("item")) {
            AnatomicaId item = f.id("item");
            int count = f.optionalInteger("count").orElse(1);
            output = f.check("count", () -> new MaturationDefinition.Output.Item(item, count));
        } else {
            throw f.error("Expected \"implant\" or \"item\"");
        }
        int minStage = f.optionalInteger("min_stage").orElse(0);
        boolean reset = f.bool("reset", true);
        return f.check("min_stage", () -> new MaturationDefinition.Extract(output, minStage, reset));
    }

    private static void requireCategory(JsonFields f, String key, AnatomicaId category, Set<AnatomicaId> known) {
        if (!known.contains(category)) {
            throw f.error(key, "Unknown slot category '" + category + "'");
        }
    }
}
