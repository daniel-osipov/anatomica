package io.github.danielosipov.anatomica.internal.data;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.api.condition.ConditionContext;
import io.github.danielosipov.anatomica.api.condition.ConditionType;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.condition.Condition;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.content.AnatomicaContent;
import io.github.danielosipov.anatomica.internal.content.OriginCodecs;
import io.github.danielosipov.anatomica.internal.storage.BodyApiImpl;
import java.util.Map;
import net.minecraft.resources.ResourceKey;

/**
 * Builds the core {@link ConditionTypeRegistry} from the built-ins plus every {@link ConditionType} registered into
 * {@code anatomica:condition_type} by mods.
 */
public final class ConditionTypeBridge {
    private ConditionTypeBridge() {}

    public static ConditionTypeRegistry registry() {
        ConditionTypeRegistry registry = ConditionTypeRegistry.builtIns();
        for (Map.Entry<ResourceKey<ConditionType>, ConditionType> entry : AnatomicaContent.CONDITION_TYPES.entrySet()) {
            AnatomicaId id = IdConvert.toCore(entry.getKey().location());
            ConditionType type = entry.getValue();
            try {
                registry = registry.with(id, (source, field, json, parser) -> adapt(id, parse(type, source, field, json)));
            } catch (IllegalArgumentException ex) {
                throw new IllegalStateException("Condition type '" + id + "' collides with a built-in", ex);
            }
        }
        return registry;
    }

    static ConditionType.Condition parse(ConditionType type, String source, String field, JsonObject json) {
        ConditionType.Condition condition;
        try {
            condition = type.parse(json);
        } catch (RuntimeException ex) {
            throw EffectTypeBridge.invalid(source, field, ex);
        }
        if (condition == null) {
            throw new DataValidationException(source, field, "condition type returned no condition");
        }
        return condition;
    }

    private static Condition adapt(AnatomicaId typeId, ConditionType.Condition condition) {
        return new Condition() {
            @Override
            public AnatomicaId typeId() {
                return typeId;
            }

            @Override
            public boolean test(io.github.danielosipov.anatomica.core.condition.ConditionContext context) {
                var view = BodyApiImpl.fullView(context.body(), context.installed(),
                        AnatomicaRuntime.body().serverDataPack(), BodyApiImpl.RuntimeInputs.of(context.time()));
                return condition.test(new ConditionContext(
                        view,
                        IdConvert.toMc(context.subjectImplant().orElseThrow()),
                        context.subjectOrigin().map(OriginCodecs::toApi),
                        context.time().clock().worldTime(),
                        context.time().clock().playTime()));
            }
        };
    }
}
