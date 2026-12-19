package io.github.danielosipov.anatomica.core.corpse;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.ComposableJsonMerge;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.data.JsonFields;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Corpse settings from {@code anatomica/corpse.json} (Spec 14.5, 16.2). {@code enabled} is OR-merged across every
 * namespace's file; numbers come from the library's file plus {@code anatomica/corpse_patches/}.
 *
 * @param maxLifetimeTicks corpse lifetime on {@code world_time} at decay rate 1; 0 = infinite
 */
public record CorpseConfig(boolean enabled, long maxLifetimeTicks) {
    public static final CorpseConfig DISABLED = new CorpseConfig(false, 72000L);

    public CorpseConfig {
        if (maxLifetimeTicks < 0L) {
            throw new IllegalArgumentException("maxLifetimeTicks must be >= 0");
        }
    }

    /**
     * @param files {@code corpse.json} per namespace, in load order
     * @param fallback the previous config, kept if the merged config is invalid
     */
    public static CorpseConfig load(Map<String, NamedJson> files, List<NamedJson> patches, CorpseConfig fallback,
            Consumer<String> errors) {
        try {
            boolean enabled = false;
            for (NamedJson file : files.values()) {
                enabled |= JsonFields.of(file).bool("enabled", false);
            }
            NamedJson library = files.get(CoreIds.NAMESPACE);
            JsonObject merged = library == null ? new JsonObject() : library.json().deepCopy();
            String src = library == null ? "anatomica/corpse.json" : library.sourceName();
            for (NamedJson patch : patches) {
                merged = ComposableJsonMerge.merge(merged, patch.json());
                src = patch.sourceName();
            }
            JsonFields f = JsonFields.of(src, merged);
            if (!f.has("max_lifetime")) {
                return new CorpseConfig(enabled, fallback.maxLifetimeTicks());
            }
            return new CorpseConfig(enabled,
                    f.nonNegative("max_lifetime") == 0.0 ? 0L : f.positiveLong("max_lifetime"));
        } catch (DataValidationException ex) {
            errors.accept("Keeping previous corpse config: " + ex.getMessage());
        } catch (IllegalArgumentException ex) {
            errors.accept("Keeping previous corpse config: " + ex.getMessage());
        }
        return fallback;
    }
}
