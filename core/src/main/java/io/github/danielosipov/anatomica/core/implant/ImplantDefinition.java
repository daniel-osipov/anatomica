package io.github.danielosipov.anatomica.core.implant;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.AbilityDefinition;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.SlotDefinition;
import io.github.danielosipov.anatomica.core.condition.Condition;
import io.github.danielosipov.anatomica.core.death.OnDeath;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.effect.EffectSet;
import io.github.danielosipov.anatomica.core.hud.HudItem;
import io.github.danielosipov.anatomica.core.maturation.MaturationDefinition;
import io.github.danielosipov.anatomica.core.resource.ImplantResourceUse;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Fully patched and validated implant definition (Spec 14.1).
 *
 * @param targets parts a replacement may replace (empty for extensions)
 * @param slotCategories categories an extension fits (empty fits only uncategorized slots)
 * @param providedSlots slots this implant provides while installed, keyed by slot ID
 * @param inheritFunctions whether a replacement provides the replaced part's default functions
 * @param providedFunctions functions added through {@code anatomica:provides_function} effects
 * @param effects all effect blocks, raw; synced to clients and re-parsed leniently there
 * @param rawJson the merged definition, for {@code data dump}
 * @param effectSet the parsed effect blocks
 * @param resourceUses how this implant takes part in each resource (server only)
 * @param maturation maturation counters keyed by counter ID (server only)
 * @param onDeath where the implant goes on death (server only, Spec 16.1)
 * @param items item IDs and {@code #tags} that count as this implant without its component (Spec 14.2.1)
 * @param item the item the implant is when it did not come from one, e.g. on a mob; empty for the generic one
 *             (Spec 14.2)
 * @param attachOnUse whether using the item puts the implant into the first free place of its user (Spec 14.2.2)
 * @param variants the effective definition of each variant (Spec 5.1); a variant has none of its own
 * @param upkeep what the implant draws from a pool to stay powered (server only, Spec 6.2)
 * @param hud rows the implant adds to its owner's HUD, keyed by row ID (Spec 13)
 * @param visual how the implant renders; present means other players see it (Spec 11.2, 11.3, 15.2)
 */
public record ImplantDefinition(
        AnatomicaId id,
        ImplantKind kind,
        Set<AnatomicaId> targets,
        Set<AnatomicaId> slotCategories,
        Set<AnatomicaId> tags,
        Optional<Condition> condition,
        Map<String, SlotDefinition> providedSlots,
        boolean inheritFunctions,
        Set<AnatomicaId> providedFunctions,
        JsonObject effects,
        OptionalInt customModelData,
        JsonObject rawJson,
        EffectSet effectSet,
        Map<AnatomicaId, ImplantResourceUse> resourceUses,
        Map<String, MaturationDefinition> maturation,
        OnDeath onDeath,
        Optional<ImplantVisual> visual,
        List<String> items,
        Optional<AnatomicaId> item,
        boolean attachOnUse,
        Map<String, ImplantDefinition> variants,
        Optional<Upkeep> upkeep,
        Map<String, HudItem> hud
) {
    public ImplantDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(condition, "condition");
        Objects.requireNonNull(customModelData, "customModelData");
        targets = Set.copyOf(targets);
        slotCategories = Set.copyOf(slotCategories);
        tags = Set.copyOf(tags);
        providedSlots = Collections.unmodifiableMap(new LinkedHashMap<>(providedSlots));
        providedFunctions = Set.copyOf(providedFunctions);
        effects = effects.deepCopy();
        rawJson = rawJson.deepCopy();
        Objects.requireNonNull(effectSet, "effectSet");
        resourceUses = Collections.unmodifiableMap(new LinkedHashMap<>(resourceUses));
        maturation = Collections.unmodifiableMap(new LinkedHashMap<>(maturation));
        Objects.requireNonNull(onDeath, "onDeath");
        Objects.requireNonNull(visual, "visual");
        items = List.copyOf(items);
        Objects.requireNonNull(item, "item");
        variants = Collections.unmodifiableMap(new LinkedHashMap<>(variants));
        Objects.requireNonNull(upkeep, "upkeep");
        hud = Collections.unmodifiableMap(new LinkedHashMap<>(hud));
    }

    /** This definition as {@code variant}; an unknown or no variant is the base (Spec 5.1, 15.1). */
    public ImplantDefinition variant(Optional<String> variant) {
        return variant.map(variants::get).orElse(this);
    }

    /** Whether {@code variant} is the base or defined. */
    public boolean hasVariant(Optional<String> variant) {
        return variant.isEmpty() || variants.containsKey(variant.get());
    }

    /** Active abilities keyed by ability ID. */
    public Map<AnatomicaId, AbilityDefinition> abilities() {
        return effectSet.abilities();
    }

    /** {@code anatomica:zoom} blocks keyed by zoom ID, which is formed like an ability ID. */
    public Map<AnatomicaId, EffectBlock.Zoom> zooms() {
        Map<AnatomicaId, EffectBlock.Zoom> out = new LinkedHashMap<>();
        effectSet.zooms().forEach((key, zoom) -> out.put(AnatomicaId.of(id.namespace(), key), zoom));
        return out;
    }

    /** IDs of {@link #abilities()}, then of {@link #zooms()}. */
    public Set<AnatomicaId> abilityAndZoomIds() {
        Set<AnatomicaId> out = new LinkedHashSet<>(abilities().keySet());
        out.addAll(zooms().keySet());
        return out;
    }

    /**
     * Whether this extension fits a slot of {@code slotCategory} (uncategorized slots accept any extension).
     */
    public boolean fits(Optional<AnatomicaId> slotCategory) {
        return slotCategory.isEmpty() || slotCategories.contains(slotCategory.get());
    }

    public static Builder builder(AnatomicaId id, ImplantKind kind) {
        return new Builder(id, kind);
    }

    /** Copy with {@code newVariants} and the raw JSON they were parsed from. */
    public ImplantDefinition withVariants(Map<String, ImplantDefinition> newVariants, JsonObject newRawJson) {
        return new ImplantDefinition(id, kind, targets, slotCategories, tags, condition, providedSlots, inheritFunctions,
                providedFunctions, effects, customModelData, newRawJson, effectSet, resourceUses, maturation, onDeath,
                visual, items, item, attachOnUse, newVariants, upkeep, hud);
    }

    /** Builds a definition without variants; unset fields are empty or keep their JSON default. */
    public static final class Builder {
        private final AnatomicaId id;
        private final ImplantKind kind;
        private Set<AnatomicaId> targets = Set.of();
        private Set<AnatomicaId> slotCategories = Set.of();
        private Set<AnatomicaId> tags = Set.of();
        private Optional<Condition> condition = Optional.empty();
        private Map<String, SlotDefinition> providedSlots = Map.of();
        private boolean inheritFunctions = true;
        private Set<AnatomicaId> providedFunctions = Set.of();
        private JsonObject effects = new JsonObject();
        private OptionalInt customModelData = OptionalInt.empty();
        private JsonObject rawJson = new JsonObject();
        private EffectSet effectSet = EffectSet.EMPTY;
        private Map<AnatomicaId, ImplantResourceUse> resourceUses = Map.of();
        private Map<String, MaturationDefinition> maturation = Map.of();
        private OnDeath onDeath = OnDeath.DEFAULT;
        private Optional<ImplantVisual> visual = Optional.empty();
        private List<String> items = List.of();
        private Optional<AnatomicaId> item = Optional.empty();
        private boolean attachOnUse;
        private Optional<Upkeep> upkeep = Optional.empty();
        private Map<String, HudItem> hud = Map.of();

        private Builder(AnatomicaId id, ImplantKind kind) {
            this.id = id;
            this.kind = kind;
        }

        public Builder targets(Set<AnatomicaId> targets) {
            this.targets = targets;
            return this;
        }

        public Builder slotCategories(Set<AnatomicaId> slotCategories) {
            this.slotCategories = slotCategories;
            return this;
        }

        public Builder tags(Set<AnatomicaId> tags) {
            this.tags = tags;
            return this;
        }

        public Builder condition(Optional<Condition> condition) {
            this.condition = condition;
            return this;
        }

        public Builder providedSlots(Map<String, SlotDefinition> providedSlots) {
            this.providedSlots = providedSlots;
            return this;
        }

        public Builder inheritFunctions(boolean inheritFunctions) {
            this.inheritFunctions = inheritFunctions;
            return this;
        }

        public Builder providedFunctions(Set<AnatomicaId> providedFunctions) {
            this.providedFunctions = providedFunctions;
            return this;
        }

        public Builder effects(JsonObject effects) {
            this.effects = effects;
            return this;
        }

        public Builder customModelData(OptionalInt customModelData) {
            this.customModelData = customModelData;
            return this;
        }

        public Builder rawJson(JsonObject rawJson) {
            this.rawJson = rawJson;
            return this;
        }

        public Builder effectSet(EffectSet effectSet) {
            this.effectSet = effectSet;
            return this;
        }

        public Builder resourceUses(Map<AnatomicaId, ImplantResourceUse> resourceUses) {
            this.resourceUses = resourceUses;
            return this;
        }

        public Builder maturation(Map<String, MaturationDefinition> maturation) {
            this.maturation = maturation;
            return this;
        }

        public Builder onDeath(OnDeath onDeath) {
            this.onDeath = onDeath;
            return this;
        }

        public Builder visual(Optional<ImplantVisual> visual) {
            this.visual = visual;
            return this;
        }

        public Builder items(List<String> items) {
            this.items = items;
            return this;
        }

        public Builder item(Optional<AnatomicaId> item) {
            this.item = item;
            return this;
        }

        public Builder attachOnUse(boolean attachOnUse) {
            this.attachOnUse = attachOnUse;
            return this;
        }

        public Builder upkeep(Optional<Upkeep> upkeep) {
            this.upkeep = upkeep;
            return this;
        }

        public Builder hud(Map<String, HudItem> hud) {
            this.hud = hud;
            return this;
        }

        public ImplantDefinition build() {
            return new ImplantDefinition(id, kind, targets, slotCategories, tags, condition, providedSlots,
                    inheritFunctions, providedFunctions, effects, customModelData, rawJson, effectSet, resourceUses,
                    maturation, onDeath, visual, items, item, attachOnUse, Map.of(), upkeep, hud);
        }
    }
}
