package io.github.danielosipov.anatomica.core.data;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.body.BodySide;
import io.github.danielosipov.anatomica.core.body.FunctionDefinition;
import io.github.danielosipov.anatomica.core.body.HitboxConfig;
import io.github.danielosipov.anatomica.core.body.HitboxConfig.PoseDimensions;
import io.github.danielosipov.anatomica.core.body.HoppingConfig;
import io.github.danielosipov.anatomica.core.body.HoppingConfig.BothLegsConfig;
import io.github.danielosipov.anatomica.core.body.HoppingConfig.OneLegConfig;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.body.PartKind;
import io.github.danielosipov.anatomica.core.body.RenderBone;
import io.github.danielosipov.anatomica.core.body.SlotDefinition;
import io.github.danielosipov.anatomica.core.picking.Box;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Pure-Java parser and composable patch merger for functions, body schemas, and model tuning JSONs.
 */
public final class BodySchemaJsonLoader {

    public record NamedJson(String sourceName, JsonObject json) {
        public NamedJson {
            Objects.requireNonNull(sourceName, "sourceName");
            Objects.requireNonNull(json, "json");
        }
    }

    private BodySchemaJsonLoader() {}

    public static FunctionDefinition parseFunction(AnatomicaId id, String sourceName, JsonObject json) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(sourceName, "sourceName");
        Objects.requireNonNull(json, "json");
        return new FunctionDefinition(id);
    }

    public static BodySchema loadBodySchema(
            Map<AnatomicaId, NamedJson> functionFiles,
            NamedJson baseBodyFile,
            List<NamedJson> bodyPatches
    ) {
        Objects.requireNonNull(functionFiles, "functionFiles");
        Objects.requireNonNull(baseBodyFile, "baseBodyFile");
        Objects.requireNonNull(bodyPatches, "bodyPatches");

        Map<AnatomicaId, FunctionDefinition> functions = new LinkedHashMap<>();
        for (Map.Entry<AnatomicaId, NamedJson> entry : functionFiles.entrySet()) {
            NamedJson named = entry.getValue();
            functions.put(entry.getKey(), parseFunction(entry.getKey(), named.sourceName(), named.json()));
        }

        JsonObject mergedBody = baseBodyFile.json().deepCopy();
        for (NamedJson patch : bodyPatches) {
            try {
                mergedBody = ComposableJsonMerge.merge(mergedBody, patch.json());
            } catch (IllegalArgumentException ex) {
                throw new DataValidationException(patch.sourceName(), "patch", ex.getMessage());
            }
        }

        String bodySource = baseBodyFile.sourceName();
        JsonFields body = JsonFields.of(bodySource, mergedBody);
        body.object("parts");
        Map<AnatomicaId, PartDefinition> parts = new LinkedHashMap<>();
        body.objects("parts").forEach((rawId, part) -> {
            AnatomicaId partId = JsonFields.parseId(bodySource, part.path(), rawId);
            parts.put(partId, parsePart(partId, part, functions));
        });

        JsonObject functionSources = new JsonObject();
        functionFiles.forEach((id, named) -> functionSources.add(id.toString(), named.json().deepCopy()));
        JsonObject source = new JsonObject();
        source.add("functions", functionSources);
        source.add("body", mergedBody);
        return new BodySchema(parts, functions, Optional.of(source));
    }

    /** Parses a schema back from its {@linkplain BodySchema#source() merged source JSON}. */
    public static BodySchema fromSource(String sourceName, JsonObject source) {
        Objects.requireNonNull(sourceName, "sourceName");
        Objects.requireNonNull(source, "source");
        JsonFields f = JsonFields.of(sourceName, source);
        f.object("functions");
        Map<AnatomicaId, NamedJson> functions = new LinkedHashMap<>();
        f.objects("functions").forEach((id, function) -> functions.put(
                JsonFields.parseId(sourceName, function.path(), id), new NamedJson(sourceName, function.json())));
        return loadBodySchema(functions, new NamedJson(sourceName, f.object("body").json()), List.of());
    }

    private static PartDefinition parsePart(AnatomicaId partId, JsonFields f,
            Map<AnatomicaId, FunctionDefinition> knownFunctions) {
        PartKind kind = f.choice("kind", PartKind::fromWire);
        BodySide side = f.choice("side", BodySide.fromWire("none"), BodySide::fromWire);
        RenderBone renderBone = f.choice("render_bone", RenderBone.NONE, RenderBone::fromWire);

        Set<AnatomicaId> defaultFunctions = f.idSet("default_functions");
        for (AnatomicaId fnId : defaultFunctions) {
            if (!knownFunctions.isEmpty() && !knownFunctions.containsKey(fnId)) {
                throw f.error("default_functions", "Unknown function '" + fnId + "'");
            }
        }

        Map<String, SlotDefinition> slots = new LinkedHashMap<>();
        f.objects("slots").forEach((slotId, slot) -> {
            if (slotId.isBlank()) {
                throw f.error("slots", "Slot id must not be blank");
            }
            Optional<AnatomicaId> category = slot.optionalId("category");
            Optional<BodySide> slotSide = slot.optionalString("side")
                    .map(value -> slot.choice("side", BodySide::fromWire));
            slots.put(slotId, f.check("slots." + slotId, () -> new SlotDefinition(slotId, category, slotSide)));
        });

        Optional<Box> guiMarker = f.optionalObject("gui_marker").map(BodySchemaJsonLoader::guiMarker);
        if (guiMarker.isPresent() && renderBone == RenderBone.NONE) {
            throw f.error("gui_marker", "Requires a render_bone other than 'none'");
        }

        return new PartDefinition(partId, kind, side, f.bool("removable"), f.bool("replaceable"),
                f.bool("visible", kind == PartKind.LIMB), defaultFunctions, slots, renderBone, guiMarker);
    }

    private static Box guiMarker(JsonFields f) {
        double[] from = f.vec3("from");
        double[] size = f.vec3("size");
        return f.check("size", () -> Box.fromSize(from[0], from[1], from[2], size[0], size[1], size[2]));
    }

    public static HitboxConfig parseHitboxConfig(String source, JsonObject json) {
        JsonFields legless = JsonFields.of(source, json).object("legless");
        float mobHeightFactor = legless.positiveFloat("mob_height_factor");
        if (mobHeightFactor > 1.0F) {
            throw legless.error("mob_height_factor", "Must be <= 1, got " + mobHeightFactor);
        }
        legless.object("poses");
        Map<String, PoseDimensions> poses = new LinkedHashMap<>();
        legless.objects("poses").forEach((name, pose) -> poses.put(name, new PoseDimensions(
                pose.positiveFloat("width"), pose.positiveFloat("height"), pose.positiveFloat("eye_height"))));
        if (!poses.containsKey(HitboxConfig.STANDING_POSE)) {
            throw legless.error("poses.standing", "Missing required 'standing' pose");
        }
        return new HitboxConfig(legless.floatNumber("model_y_offset"), mobHeightFactor, poses);
    }

    public static HoppingConfig parseHoppingConfig(String source, JsonObject json) {
        JsonFields f = JsonFields.of(source, json);
        JsonFields one = f.object("one_leg_missing");
        JsonFields both = f.object("both_legs_missing");
        return new HoppingConfig(
                new OneLegConfig(one.number("movement_speed_multiplier"), one.bool("allow_sprint", false)),
                new BothLegsConfig(both.number("movement_speed_multiplier"), both.number("jump_strength_multiplier"),
                        both.number("hop_forward_impulse"), both.bool("allow_sprint", false)));
    }
}
