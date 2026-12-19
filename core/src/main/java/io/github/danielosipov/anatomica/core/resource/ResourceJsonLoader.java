package io.github.danielosipov.anatomica.core.resource;

import com.google.gson.JsonPrimitive;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.data.JsonFields;
import io.github.danielosipov.anatomica.core.data.TargetedPatches;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectSet;
import io.github.danielosipov.anatomica.core.hud.ResourceHud;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Consumer;

/**
 * Loads {@code anatomica/resource/} definitions and targeted {@code anatomica/resource_patches/} (Spec 6, 14.4).
 * Each invalid resource is reported and skipped.
 */
public final class ResourceJsonLoader {
    public static final int SCHEMA_VERSION = 1;

    private ResourceJsonLoader() {}

    public static Map<AnatomicaId, ResourceDefinition> load(Map<AnatomicaId, NamedJson> files, List<NamedJson> patches,
            EffectParser effects, Consumer<String> errors) {
        TargetedPatches.Result patched = TargetedPatches.apply(files, patches, "resource", errors);
        Map<AnatomicaId, ResourceDefinition> out = new LinkedHashMap<>();
        for (Map.Entry<AnatomicaId, NamedJson> entry : patched.merged().entrySet()) {
            try {
                out.put(entry.getKey(), parse(entry.getKey(), entry.getValue(), effects));
            } catch (DataValidationException ex) {
                errors.accept("Skipping resource '" + entry.getKey() + "': " + ex.getMessage());
            }
        }
        return out;
    }

    static ResourceDefinition parse(AnatomicaId id, NamedJson named, EffectParser effects) {
        JsonFields f = JsonFields.of(named);
        f.requireSchemaVersion(SCHEMA_VERSION);
        double baseMax = f.nonNegative("base_max");
        Optional<AnatomicaId> maxAttribute = effects.maxAttribute(f);
        ResourceHud hud = f.choice("hud", ResourceHud.AUTO, ResourceHud.values(), ResourceHud::wireName);
        return switch (f.string("mode", "")) {
            case "allocation" -> f.check("overflow_tiers", () ->
                    new ResourceDefinition.Allocation(id, baseMax, tiers(f, effects), maxAttribute, hud));
            case "pool" -> f.check("overflow_tiers", () -> new ResourceDefinition.Pool(id, baseMax,
                    f.number("base_regen_per_tick", 0.0), initial(f), maxAttribute, hud));
            default -> throw f.error("mode", "Expected \"allocation\" or \"pool\"");
        };
    }

    private static List<ResourceDefinition.OverflowTier> tiers(JsonFields f, EffectParser effects) {
        List<ResourceDefinition.OverflowTier> out = new ArrayList<>();
        f.objects("overflow_tiers").forEach((key, tier) -> {
            Optional<JsonFields> blocks = tier.optionalObject("effects");
            out.add(new ResourceDefinition.OverflowTier(key, tier.nonNegative("above"),
                    blocks.map(b -> effects.parseTierEffects(b.source(), b.path(), b.json())).orElse(EffectSet.EMPTY)));
        });
        return out;
    }

    /** A number, or {@code "max"} (the default). */
    private static OptionalDouble initial(JsonFields f) {
        return f.raw("initial").filter(el -> !el.equals(new JsonPrimitive("max"))).isEmpty()
                ? OptionalDouble.empty() : OptionalDouble.of(f.nonNegative("initial"));
    }
}
