package io.github.danielosipov.anatomica.core.loadout;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.data.JsonFields;
import io.github.danielosipov.anatomica.core.data.TargetedPatches;
import io.github.danielosipov.anatomica.core.effect.EffectJson;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.loadout.MobLoadoutDefinition.Candidate;
import io.github.danielosipov.anatomica.core.loadout.MobLoadoutDefinition.LoadoutSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/**
 * Loads {@code anatomica/mob_loadout/} and targeted {@code anatomica/mob_loadout_patches/} (Spec 4.1, 14). An invalid
 * loadout is reported and skipped. One that names an unknown implant stays, because its mod may just be missing.
 */
public final class MobLoadoutJsonLoader {
    public static final int SCHEMA_VERSION = 1;
    private static final int MAX_WEIGHT = 1_000_000;

    private MobLoadoutJsonLoader() {}

    public static Map<AnatomicaId, MobLoadoutDefinition> load(Map<AnatomicaId, NamedJson> files, List<NamedJson> patches,
            Set<AnatomicaId> knownImplants, Consumer<String> errors, Consumer<String> warnings) {
        Map<AnatomicaId, MobLoadoutDefinition> out = new LinkedHashMap<>();
        TargetedPatches.apply(files, patches, "mob loadout", errors).merged().forEach((id, named) -> {
            try {
                MobLoadoutDefinition def = parse(id, named);
                out.put(id, def);
                Set<String> unknown = new TreeSet<>();
                def.sets().forEach(set -> set.implants().stream().map(c -> c.entry().implantId())
                        .filter(implant -> !knownImplants.contains(implant)).forEach(i -> unknown.add(i.toString())));
                if (!unknown.isEmpty()) {
                    warnings.accept("Mob loadout '" + id + "' names unknown implants " + unknown + "; they are left out");
                }
            } catch (DataValidationException ex) {
                errors.accept("Skipping mob loadout '" + id + "': " + ex.getMessage());
            }
        });
        return out;
    }

    private static MobLoadoutDefinition parse(AnatomicaId id, NamedJson named) {
        JsonFields f = JsonFields.of(named);
        f.requireSchemaVersion(SCHEMA_VERSION);
        List<LoadoutSet> sets = f.objectList("sets").stream().map(MobLoadoutJsonLoader::set).toList();
        if (sets.isEmpty()) {
            throw f.error("sets", "Expected at least one set");
        }
        return new MobLoadoutDefinition(id, f.idOrTagList("entities", true), f.fraction("chance", 1.0),
                f.has("spawn_types") ? Set.copyOf(f.stringList("spawn_types")) : Set.of(), sets, named.json());
    }

    private static LoadoutSet set(JsonFields f) {
        List<Candidate> implants = f.objectList("implants").stream()
                .map(implant -> new Candidate(implant(implant), implant.fraction("chance", 1.0))).toList();
        return new LoadoutSet(f.integer("weight", 1, 1, MAX_WEIGHT), f.idSet("missing"), implants);
    }

    private static ImplantEntry implant(JsonFields f) {
        AnatomicaId id = f.id("id");
        Optional<SlotAddress.PartSlot> slot = f.has("slot") ? Optional.of(EffectJson.partSlot(f)) : Optional.empty();
        return f.check(() -> new ImplantEntry(id, f.optionalString("variant"), f.optionalId("part"), slot));
    }
}
