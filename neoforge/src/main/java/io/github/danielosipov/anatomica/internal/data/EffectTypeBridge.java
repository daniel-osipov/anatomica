package io.github.danielosipov.anatomica.internal.data;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.api.effect.EffectType;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import io.github.danielosipov.anatomica.internal.content.AnatomicaContent;
import io.github.danielosipov.anatomica.internal.runtime.VanillaActions;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceKey;

/**
 * Builds the core {@link EffectTypeRegistry} from the built-ins plus every {@link EffectType} registered into
 * {@code anatomica:effect_type} by mods. The parsed {@link EffectType.Action} is the core action's handle.
 */
public final class EffectTypeBridge {
    private EffectTypeBridge() {}

    /**
     * @param registries the reloading registries, for the actions decoded with Vanilla codecs
     *     ({@link VanillaActions})
     */
    public static EffectTypeRegistry registry(HolderLookup.Provider registries) {
        EffectTypeRegistry registry = EffectTypeRegistry.builtIns();
        for (Map.Entry<AnatomicaId, EffectTypeRegistry.ActionFactory> vanilla : VanillaActions.factories(registries)
                .entrySet()) {
            registry = registry.with(vanilla.getKey(), vanilla.getValue());
        }
        for (Map.Entry<ResourceKey<EffectType>, EffectType> entry : AnatomicaContent.EFFECT_TYPES.entrySet()) {
            AnatomicaId id = IdConvert.toCore(entry.getKey().location());
            EffectType type = entry.getValue();
            try {
                registry = registry.with(id, (source, field, json) -> parse(type, source, field, json));
            } catch (IllegalArgumentException ex) {
                throw new IllegalStateException("Effect type '" + id + "' collides with a built-in", ex);
            }
        }
        return registry;
    }

    private static EffectType.Action parse(EffectType type, String source, String field, JsonObject json) {
        EffectType.Action action;
        try {
            action = type.parse(json);
        } catch (IllegalArgumentException ex) {
            throw new DataValidationException(source, field, ex.getMessage());
        }
        if (action == null) {
            throw new DataValidationException(source, field, "effect type returned no action");
        }
        return action;
    }
}
