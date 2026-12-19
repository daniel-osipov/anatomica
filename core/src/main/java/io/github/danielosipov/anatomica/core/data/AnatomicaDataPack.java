package io.github.danielosipov.anatomica.core.data;

import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.corpse.CorpseConfig;
import io.github.danielosipov.anatomica.core.deficit.DeficitDefinition;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.loadout.MobLoadoutDefinition;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

/**
 * Immutable snapshot of loaded Anatomica datapack content: the body schema, the model configs and a value for each of
 * the {@link DatapackSections}.
 */
public final class AnatomicaDataPack {
    private final BodySchema schema;
    private final ModelConfigs models;
    private final Map<DatapackSection<?>, Object> sections;

    private AnatomicaDataPack(BodySchema schema, ModelConfigs models, Map<DatapackSection<?>, Object> sections) {
        this.schema = Objects.requireNonNull(schema, "schema");
        this.models = Objects.requireNonNull(models, "models");
        this.sections = Map.copyOf(sections);
    }

    /** A pack whose sections are all empty. */
    public static AnatomicaDataPack of(BodySchema schema, ModelConfigs models) {
        return new AnatomicaDataPack(schema, models, Map.of());
    }

    /**
     * Returns the canonical built-in datapack parsed from shipped JSON resources.
     */
    public static AnatomicaDataPack builtInDefault() {
        return AnatomicaDataPackLoader.builtInDefault();
    }

    /** Copy of this pack with another value for {@code section}. */
    public <T> AnatomicaDataPack with(DatapackSection<T> section, T value) {
        Map<DatapackSection<?>, Object> next = new HashMap<>(sections);
        next.put(section, section.freeze(value));
        return new AnatomicaDataPack(schema, models, next);
    }

    /** Copy of this pack with other model configs. */
    public AnatomicaDataPack withModels(ModelConfigs next) {
        return new AnatomicaDataPack(schema, next, sections);
    }

    @SuppressWarnings("unchecked") // with() only stores a section's own value type
    public <T> T get(DatapackSection<T> section) {
        Object value = sections.get(section);
        return value == null ? section.empty() : (T) value;
    }

    public BodySchema schema() {
        return schema;
    }

    public ModelConfigs models() {
        return models;
    }

    public Set<AnatomicaId> slotCategories() {
        return get(DatapackSections.SLOT_CATEGORIES);
    }

    public Map<AnatomicaId, ImplantDefinition> implants() {
        return get(DatapackSections.IMPLANTS);
    }

    public Map<AnatomicaId, ResourceDefinition> resources() {
        return get(DatapackSections.RESOURCES);
    }

    public Map<AnatomicaId, DeficitDefinition> deficits() {
        return get(DatapackSections.DEFICITS);
    }

    public CorpseConfig corpse() {
        return get(DatapackSections.CORPSE);
    }

    public Map<AnatomicaId, MobLoadoutDefinition> mobLoadouts() {
        return get(DatapackSections.MOB_LOADOUTS);
    }

    /** The current value of a model config. */
    public <T> T model(ModelSection<T> section) {
        return models.get(section);
    }

    public Optional<ResourceDefinition> resource(AnatomicaId id) {
        return Optional.ofNullable(resources().get(Objects.requireNonNull(id, "id")));
    }

    public Optional<ImplantDefinition> implant(AnatomicaId id) {
        Objects.requireNonNull(id, "id");
        return Optional.ofNullable(implants().get(id));
    }

    /** Implant {@code id} as {@code variant}; an unknown variant is the base (Spec 5.1). */
    public Optional<ImplantDefinition> implant(AnatomicaId id, Optional<String> variant) {
        return implant(id).map(def -> def.variant(variant));
    }

    /** The definition an installed instance uses, its variant included. */
    public Optional<ImplantDefinition> implant(ImplantInstanceRecord inst) {
        return implant(inst.implantId(), inst.variant());
    }

    public Set<AnatomicaId> knownImplantIds() {
        return implants().keySet();
    }

    /**
     * Freshness an item gets when it leaves a body (Spec 12.1): natural parts by their schema definition, implants
     * only if tagged {@code anatomica:biological}; empty if it does not decay or is unknown.
     */
    public OptionalLong decayTicksFor(ItemPayload payload) {
        return switch (payload) {
            case ItemPayload.NaturalPart part -> schema.part(part.partId())
                    .map(def -> OptionalLong.of(model(ModelSections.DECAY).ticksFor(def)))
                    .orElse(OptionalLong.empty());
            case ItemPayload.Implant implant -> implant(implant.implantId(), implant.variant())
                    .filter(def -> def.tags().contains(CoreIds.BIOLOGICAL_TAG)).isPresent()
                    ? OptionalLong.of(model(ModelSections.DECAY).biologicalImplantTicks())
                    : OptionalLong.empty();
            case ItemPayload.Item item -> OptionalLong.empty();
        };
    }

    /**
     * Tags of the base definition of implant {@code id}, or none if the implant is unknown.
     */
    public Set<AnatomicaId> tagsOf(AnatomicaId id) {
        ImplantDefinition def = implants().get(id);
        return def == null ? Set.of() : def.tags();
    }

    /** Tags of an installed instance, its variant included; none if the implant is unknown. */
    public Set<AnatomicaId> tagsOf(ImplantInstanceRecord inst) {
        return implant(inst).map(ImplantDefinition::tags).orElse(Set.of());
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AnatomicaDataPack other && schema.equals(other.schema) && models.equals(other.models)
                && DatapackSections.ALL.stream().allMatch(section -> get(section).equals(other.get(section)));
    }

    @Override
    public int hashCode() {
        return Objects.hash(schema, models,
                DatapackSections.ALL.stream().map(section -> (Object) get(section)).toList());
    }

    @Override
    public String toString() {
        return "AnatomicaDataPack{" + schema + ", " + models + ", " + sections + "}";
    }
}
