package io.github.danielosipov.anatomica.core.effect;

import static io.github.danielosipov.anatomica.core.effect.EffectJson.levelValue;
import static io.github.danielosipov.anatomica.core.effect.EffectJson.optionalLevelValue;
import static io.github.danielosipov.anatomica.core.effect.EffectJson.positiveAmounts;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.ability.AbilityDefinition;
import io.github.danielosipov.anatomica.core.ability.AbilityInput;
import io.github.danielosipov.anatomica.core.condition.Condition;
import io.github.danielosipov.anatomica.core.condition.ConditionParser;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.data.JsonFields;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Parses effect block objects keyed by effect key (Spec 8.2, 14.5). Blocks referencing an attribute or mob effect
 * that is not registered are skipped with a warning, never an error (Spec 8.1).
 */
public final class EffectParser {
    /** Effect keys become parts of attribute modifier IDs, so they use resource-location path characters. */
    private static final Pattern KEY_PATTERN = Pattern.compile("[a-z0-9_.-]+");
    private static final String REQUIREMENTS = "requirements";
    private static final String ON_RELEASE = "on_release";
    private static final List<String> RESULT_KEYS = List.of("cancel", "scale", "add", "reflect");

    /**
     * Turns one Vanilla predicate of a {@code requirements} block (a {@code minecraft:predicate} ID string or an inline
     * loot condition object) into an opaque handle the platform tests later.
     */
    @FunctionalInterface
    public interface PredicateFactory {
        /**
         * @throws DataValidationException naming {@code field} if the predicate is invalid
         */
        Object create(String source, String field, JsonElement json);

        /** Keeps a deep copy of the JSON; for pure-Java callers and clients, which never test predicates. */
        PredicateFactory OPAQUE = (source, field, json) -> json.deepCopy();
    }

    /**
     * Platform checks and parsing mode.
     *
     * @param attributeExists whether an attribute ID is registered
     * @param mobEffectExists whether a mob effect ID is registered
     * @param lenientActions client mode: unknown action types become {@link EffectAction.Opaque} instead of errors
     * @param conditionTypes condition types for the body condition of {@code requirements}
     * @param predicates parses the Vanilla predicates of {@code requirements}
     */
    public record Options(Predicate<AnatomicaId> attributeExists, Predicate<AnatomicaId> mobEffectExists,
            boolean lenientActions, ConditionTypeRegistry conditionTypes, PredicateFactory predicates) {
        /** Every ID exists; strict actions. For pure-Java tests and the bundled defaults. */
        public static final Options ACCEPT_ALL = new Options(id -> true, id -> true, false);
        /** Every ID exists; unknown actions are opaque. For decoding synced definitions on a client. */
        public static final Options CLIENT = new Options(id -> true, id -> true, true);

        public Options {
            Objects.requireNonNull(attributeExists, "attributeExists");
            Objects.requireNonNull(mobEffectExists, "mobEffectExists");
            Objects.requireNonNull(conditionTypes, "conditionTypes");
            Objects.requireNonNull(predicates, "predicates");
        }

        /** Built-in condition types and opaque predicates. */
        public Options(Predicate<AnatomicaId> attributeExists, Predicate<AnatomicaId> mobEffectExists,
                boolean lenientActions) {
            this(attributeExists, mobEffectExists, lenientActions, ConditionTypeRegistry.builtIns(),
                    PredicateFactory.OPAQUE);
        }
    }

    private enum Placement { IMPLANT, TIER }

    @FunctionalInterface
    private interface BlockReader {
        /**
         * @param abilityId the ID of an ability declared by this block
         * @return empty if the block is skipped with a warning
         */
        Optional<EffectBlock> read(JsonFields f, AnatomicaId abilityId);
    }

    /** @param implantOnly whether overflow tiers reject the type */
    private record BlockType(boolean implantOnly, BlockReader reader) {
        static BlockType implantOnly(BlockReader reader) {
            return new BlockType(true, reader);
        }

        static BlockType anywhere(BlockReader reader) {
            return new BlockType(false, reader);
        }
    }

    private final EffectActionParser actions;
    private final Options options;
    private final Set<AnatomicaId> functions;
    private final Consumer<String> warnings;
    private final Map<AnatomicaId, BlockType> blockTypes = blockTypes();

    /**
     * @param functions known function IDs for {@code provides_function}
     * @param warnings receives skipped-entry warnings
     */
    public EffectParser(EffectTypeRegistry types, Options options, Set<AnatomicaId> functions, Consumer<String> warnings) {
        this.options = Objects.requireNonNull(options, "options");
        this.functions = Set.copyOf(functions);
        this.warnings = Objects.requireNonNull(warnings, "warnings");
        this.actions = new EffectActionParser(Objects.requireNonNull(types, "types"), options, warnings);
    }

    /** {@code max_attribute} of a resource; an unregistered one is skipped with a warning (Spec 6, 8.1). */
    public Optional<AnatomicaId> maxAttribute(JsonFields resource) {
        Optional<AnatomicaId> attribute = resource.optionalId("max_attribute");
        if (attribute.isPresent() && !options.attributeExists().test(attribute.get())) {
            warnings.accept("Skipping max_attribute in '" + resource.source() + "': attribute '" + attribute.get()
                    + "' is not registered (optional external attribute)");
            return Optional.empty();
        }
        return attribute;
    }

    /**
     * A copy of an {@code effects} object without the server-only {@code requirements} of its blocks (Spec 8.2), for
     * client projections.
     */
    public static JsonObject withoutRequirements(JsonObject effects) {
        JsonObject copy = effects.deepCopy();
        for (Map.Entry<String, JsonElement> entry : copy.entrySet()) {
            if (entry.getValue().isJsonObject()) {
                entry.getValue().getAsJsonObject().remove(REQUIREMENTS);
            }
        }
        return copy;
    }

    /** Parses an implant's {@code effects}; ability IDs use {@code implantId}'s namespace. */
    public EffectSet parseImplantEffects(String source, AnatomicaId implantId, JsonObject effects) {
        Objects.requireNonNull(implantId, "implantId");
        return parse(source, "effects", effects, Placement.IMPLANT, implantId.namespace());
    }

    /** Parses an overflow tier's {@code effects}: no functions and no abilities. */
    public EffectSet parseTierEffects(String source, String field, JsonObject effects) {
        return parse(source, field, effects, Placement.TIER, CoreIds.NAMESPACE);
    }

    private EffectSet parse(String src, String field, JsonObject effects, Placement placement, String namespace) {
        Map<String, EffectBlock> out = new LinkedHashMap<>();
        Map<String, Requirements> requirements = new LinkedHashMap<>();
        JsonFields parent = JsonFields.at(src, field, effects);
        for (Map.Entry<String, JsonElement> entry : effects.entrySet()) {
            String key = entry.getKey();
            if (!KEY_PATTERN.matcher(key).matches()) {
                throw parent.error(key, "Effect keys may only use a-z, 0-9, '_', '.' and '-'");
            }
            JsonFields f = parent.object(key);
            AnatomicaId type = f.id("type");
            Optional<EffectBlock> block = block(f, type, placement, AnatomicaId.of(namespace, key));
            if (block.isPresent()) {
                out.put(key, block.get());
                requirements.put(key, requirements(f, block.get()));
            }
        }
        validateToggles(parent, out);
        return new EffectSet(out, requirements, EffectSet.Stacking.EACH);
    }

    private Requirements requirements(JsonFields f, EffectBlock block) {
        if (!f.has(REQUIREMENTS)) {
            return Requirements.NONE;
        }
        if (block instanceof EffectBlock.ProvidesFunction) {
            throw f.error(REQUIREMENTS,
                    "provides_function takes no requirements; gate it with conditions, toggles or inactive reasons");
        }
        if (block instanceof EffectBlock.Fov || block instanceof EffectBlock.Zoom
                || block instanceof EffectBlock.CoverSight) {
            throw f.error(REQUIREMENTS, "fov, zoom and cover_sight run on the client and take no requirements; "
                    + "gate them with a toggle's controls");
        }
        JsonFields req = f.object(REQUIREMENTS);
        Optional<Condition> body = req.raw("body").map(el ->
                new ConditionParser(options.conditionTypes()).parse(req.source(), req.path("body"), el));
        List<JsonElement> list = req.raw("predicates")
                .map(el -> el instanceof JsonArray array ? array.asList() : List.of(el)).orElse(List.of());
        List<Object> predicates = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            String at = "predicates[" + i + "]";
            JsonElement p = list.get(i);
            boolean idString = p.isJsonPrimitive() && p.getAsJsonPrimitive().isString();
            if (!idString && !p.isJsonObject()) {
                throw req.error(at, "Expected a predicate ID or an inline loot condition");
            }
            if (idString) {
                JsonFields.parseId(req.source(), req.path(at), p.getAsString());
            }
            Object handle = options.predicates().create(req.source(), req.path(at), p);
            if (handle == null) {
                throw req.error(at, "Predicate factory returned no predicate");
            }
            predicates.add(handle);
        }
        return new Requirements(body, predicates);
    }

    private static void validateToggles(JsonFields effects, Map<String, EffectBlock> blocks) {
        for (Map.Entry<String, EffectBlock> entry : blocks.entrySet()) {
            if (!(entry.getValue() instanceof EffectBlock.ActiveAbility ability) || ability.ability().toggle().isEmpty()) {
                continue;
            }
            String cf = entry.getKey() + ".controls";
            for (String controlled : ability.ability().toggle().get().controls()) {
                if (!effects.json().has(controlled)) {
                    throw effects.error(cf, "Unknown effect key '" + controlled + "'");
                }
                EffectBlock target = blocks.get(controlled);
                if (controlled.equals(entry.getKey())) {
                    throw effects.error(cf, "A toggle cannot control itself");
                }
                if (target instanceof EffectBlock.ProvidesFunction) {
                    throw effects.error(cf, "A toggle cannot control provides_function '" + controlled + "'; functions stay active");
                }
                if (target instanceof EffectBlock.ActiveAbility other && other.ability().isToggle()) {
                    throw effects.error(cf, "A toggle cannot control another toggle '" + controlled + "'");
                }
            }
        }
    }

    private Optional<EffectBlock> block(JsonFields f, AnatomicaId type, Placement placement, AnatomicaId abilityId) {
        BlockType known = blockTypes.get(type);
        if (known == null) {
            throw f.error("type", actions.isAction(type)
                    ? "Action type '" + type + "' is only allowed inside a hook's or ability's \"actions\""
                    : "Unknown effect type '" + type + "'");
        }
        if (known.implantOnly() && placement != Placement.IMPLANT) {
            throw f.error("type", "Effect type '" + type + "' is not allowed here");
        }
        return known.reader().read(f, abilityId);
    }

    private Map<AnatomicaId, BlockType> blockTypes() {
        Map<AnatomicaId, BlockType> out = new HashMap<>();
        out.put(EffectTypeRegistry.PROVIDES_FUNCTION, BlockType.implantOnly((f, id) -> providesFunction(f)));
        out.put(EffectTypeRegistry.ATTRIBUTE_MODIFIER, BlockType.anywhere((f, id) -> attributeModifier(f)));
        out.put(EffectTypeRegistry.MOB_EFFECT, BlockType.anywhere((f, id) -> mobEffect(f)));
        out.put(EffectTypeRegistry.EFFECT_IMMUNITY, BlockType.anywhere((f, id) ->
                Optional.of(new EffectBlock.EffectImmunity(f.idOrTagList("effects", true)))));
        out.put(EffectTypeRegistry.CONCEAL, BlockType.anywhere((f, id) -> Optional.of(conceal(f))));
        out.put(EffectTypeRegistry.FOV, BlockType.implantOnly((f, id) ->
                Optional.of(new EffectBlock.Fov(f.positive("multiplier")))));
        out.put(EffectTypeRegistry.ZOOM, BlockType.implantOnly((f, id) -> Optional.of(zoom(f))));
        out.put(EffectTypeRegistry.COVER_SIGHT, BlockType.implantOnly((f, id) -> Optional.of(coverSight(f))));
        out.put(EffectTypeRegistry.ACTIVE_ABILITY, BlockType.implantOnly((f, id) -> Optional.of(activeAbility(f, id))));
        out.put(EffectTypeRegistry.PREVENT_DEATH, BlockType.implantOnly((f, id) -> Optional.of(preventDeath(f))));
        for (EffectBlock.HookKind kind : EffectBlock.HookKind.values()) {
            out.put(CoreIds.id(kind.typePath()), new BlockType(kind.isLifecycle(), (f, id) -> Optional.of(hook(f, kind))));
        }
        return Map.copyOf(out);
    }

    private Optional<EffectBlock> providesFunction(JsonFields f) {
        AnatomicaId fn = f.id("function");
        if (!functions.contains(fn)) {
            throw f.error("function", "Unknown function '" + fn + "'");
        }
        return Optional.of(new EffectBlock.ProvidesFunction(fn));
    }

    private Optional<EffectBlock> attributeModifier(JsonFields f) {
        AnatomicaId attribute = f.id("attribute");
        LevelValue amount = levelValue(f, "amount");
        EffectBlock.Operation op = operation(f);
        if (!options.attributeExists().test(attribute)) {
            warnings.accept("Skipping effect '" + f.path() + "' in '" + f.source() + "': attribute '" + attribute
                    + "' is not registered (optional external attribute)");
            return Optional.empty();
        }
        return Optional.of(new EffectBlock.AttributeModifier(attribute, amount, op));
    }

    private Optional<EffectBlock> mobEffect(JsonFields f) {
        AnatomicaId effect = f.id("effect");
        LevelValue amplifier = levelValue(f, "amplifier", 0.0);
        boolean ambient = f.bool("ambient", false);
        boolean particles = f.bool("particles", false);
        if (!actions.mobEffectKnown(f, effect)) {
            return Optional.empty();
        }
        return Optional.of(new EffectBlock.MobEffect(effect, amplifier, ambient, particles));
    }

    private static EffectBlock.Conceal conceal(JsonFields f) {
        List<String> implants = f.idOrTagList("implants", false);
        Set<AnatomicaId> parts = f.idSet("parts");
        if (implants.isEmpty() && parts.isEmpty()) {
            throw f.error("conceal needs \"implants\" or \"parts\"");
        }
        return new EffectBlock.Conceal(implants, parts,
                f.choice("show_as", EffectBlock.ShowAs.fromWire("natural"), EffectBlock.ShowAs::fromWire));
    }

    private static EffectBlock.CoverSight coverSight(JsonFields f) {
        return new EffectBlock.CoverSight(
                f.choice("side", EffectBlock.CoverSide.HOST, EffectBlock.CoverSide.values(),
                        EffectBlock.CoverSide::wireName),
                f.has("coverage") ? OptionalDouble.of(f.positiveFraction("coverage")) : OptionalDouble.empty(),
                f.has("soft_edge") ? OptionalDouble.of(f.fraction("soft_edge")) : OptionalDouble.empty());
    }

    private EffectBlock.ActiveAbility activeAbility(JsonFields f, AnatomicaId id) {
        AbilityInput input = f.choice("input", AbilityInput.KEYBIND, AbilityInput::fromWire);
        long cooldown = f.integer("cooldown", 0, 0, Integer.MAX_VALUE);
        Map<AnatomicaId, Double> costs = positiveAmounts(f, "costs");
        String mode = f.string("mode", "activate");
        Optional<AbilityDefinition.Toggle> toggle = switch (mode) {
            case "activate" -> {
                for (String key : List.of("controls", "initially", "drain_per_tick")) {
                    if (f.json().has(key)) {
                        throw f.error(key, "Only \"mode\": \"toggle\" abilities take '" + key + "'");
                    }
                }
                yield Optional.empty();
            }
            case "toggle" -> {
                if (f.json().has(ON_RELEASE)) {
                    throw f.error(ON_RELEASE, "A \"mode\": \"toggle\" ability stays on when its key is released");
                }
                yield Optional.of(toggle(f));
            }
            default -> throw f.error("mode", "Expected \"activate\" or \"toggle\"");
        };
        return new EffectBlock.ActiveAbility(new AbilityDefinition(id, input, cooldown, costs, actions.actions(f),
                actions.actions(f, ON_RELEASE), toggle));
    }

    private EffectBlock.PreventDeath preventDeath(JsonFields f) {
        float health = f.has("health") ? f.positiveFloat("health") : 1.0F;
        long cooldown = f.integer("cooldown", 0, 0, Integer.MAX_VALUE);
        return new EffectBlock.PreventDeath(health, cooldown, actions.actions(f));
    }

    private static EffectBlock.Zoom zoom(JsonFields f) {
        List<Double> levels = new ArrayList<>();
        double[] raw = f.numbers("levels");
        if (raw.length == 0) {
            throw f.error("levels", "Expected a non-empty array of FOV factors");
        }
        for (int i = 0; i < raw.length; i++) {
            if (raw[i] <= 0.0 || raw[i] > 1.0) {
                throw f.error("levels[" + i + "]", "Expected a FOV factor in (0, 1]");
            }
            levels.add(raw[i]);
        }
        boolean auto = f.raw("sensitivity").filter(el -> !el.equals(new JsonPrimitive("auto"))).isEmpty();
        JsonFields sounds = f.objectOrEmpty("sounds");
        return new EffectBlock.Zoom(levels, f.either("activation", "toggle", "hold", false), f.bool("scroll", true),
                auto ? Optional.empty() : Optional.of(f.positive("sensitivity")),
                f.json().has("transition_ticks")
                        ? OptionalInt.of(f.integer("transition_ticks", 0, Integer.MAX_VALUE))
                        : OptionalInt.empty(),
                f.bool("hide_hand", true), f.bool("first_person_only", true),
                f.choice("overlay", EffectBlock.ZoomOverlay.NONE, EffectBlock.ZoomOverlay.values(),
                        EffectBlock.ZoomOverlay::wireName),
                sounds.optionalId("in"), sounds.optionalId("out"));
    }

    private EffectBlock.Hook hook(JsonFields f, EffectBlock.HookKind kind) {
        int interval = kind == EffectBlock.HookKind.TICK
                ? f.integer("interval", 1, Integer.MAX_VALUE)
                : 0;
        double chance = f.fraction("chance", 1.0);
        List<String> damageTypes = List.of();
        if (f.json().has("damage_types")) {
            if (!kind.isDamage()) {
                throw f.error("damage_types", "Only damage hooks filter by damage type");
            }
            damageTypes = f.idOrTagList("damage_types", false);
        }
        Optional<EffectBlock.IncomingResult> result = Optional.empty();
        boolean hasResult = RESULT_KEYS.stream().anyMatch(f.json()::has);
        if (hasResult && kind != EffectBlock.HookKind.INCOMING_DAMAGE) {
            throw f.error("Only on_incoming_damage sets cancel, scale, add or reflect");
        }
        if (hasResult) {
            result = Optional.of(new EffectBlock.IncomingResult(f.bool("cancel", false),
                    optionalLevelValue(f, "scale"), optionalLevelValue(f, "add"),
                    optionalLevelValue(f, "reflect")));
        }
        return new EffectBlock.Hook(kind, interval, chance, damageTypes, result, actions.actions(f));
    }

    private static AbilityDefinition.Toggle toggle(JsonFields f) {
        return new AbilityDefinition.Toggle(f.either("initially", "on", "off", true),
                f.has("controls") ? new LinkedHashSet<>(f.stringList("controls")) : Set.of(),
                positiveAmounts(f, "drain_per_tick"));
    }

    private static EffectBlock.Operation operation(JsonFields f) {
        return f.choice("operation", EffectBlock.Operation.values(), EffectBlock.Operation::wireName);
    }
}
