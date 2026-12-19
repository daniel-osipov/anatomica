package io.github.danielosipov.anatomica.core.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Applies {@code *_patches/} files that name their {@code target} definition (Spec 14.5), in load order.
 */
public final class TargetedPatches {
    private static final String TARGET = "target";

    private TargetedPatches() {}

    /** Patched definitions plus the number of patches applied. */
    public record Result(Map<AnatomicaId, NamedJson> merged, int applied) {}

    /**
     * @param label what the patches target, for error messages (for example {@code "implant"})
     */
    public static Result apply(Map<AnatomicaId, NamedJson> files, List<NamedJson> patches, String label,
            Consumer<String> errors) {
        Map<AnatomicaId, NamedJson> merged = new LinkedHashMap<>(files);
        int applied = 0;
        for (NamedJson patch : patches) {
            try {
                JsonObject body = patch.json().deepCopy();
                JsonElement target = body.remove(TARGET);
                if (target == null || !target.isJsonPrimitive()) {
                    throw new DataValidationException(patch.sourceName(), TARGET, "Patch must name its target " + label + " ID");
                }
                AnatomicaId targetId = JsonFields.parseId(patch.sourceName(), TARGET, target.getAsString());
                NamedJson base = merged.get(targetId);
                if (base == null) {
                    throw new DataValidationException(patch.sourceName(), TARGET, "Unknown target " + label + " '" + targetId + "'");
                }
                merged.put(targetId, new NamedJson(base.sourceName(), ComposableJsonMerge.merge(base.json(), body)));
                applied++;
            } catch (DataValidationException ex) {
                errors.accept(ex.getMessage());
            } catch (IllegalArgumentException ex) {
                errors.accept(new DataValidationException(patch.sourceName(), "patch", ex.getMessage()).getMessage());
            }
        }
        return new Result(merged, applied);
    }
}
