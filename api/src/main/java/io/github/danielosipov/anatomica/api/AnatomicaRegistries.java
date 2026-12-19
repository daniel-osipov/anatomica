package io.github.danielosipov.anatomica.api;

import io.github.danielosipov.anatomica.api.effect.EffectType;
import io.github.danielosipov.anatomica.api.condition.ConditionType;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStepType;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * Keys of the code registries Anatomica creates. Register into them with {@code DeferredRegister.create(key, modId)}.
 */
public final class AnatomicaRegistries {
    /** Custom implant condition types ({@code anatomica:condition_type}). */
    public static final ResourceKey<Registry<ConditionType>> CONDITION_TYPE =
            ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("anatomica", "condition_type"));

    /** Custom procedure step types ({@code anatomica:procedure_step_type}). */
    public static final ResourceKey<Registry<ProcedureStepType>> PROCEDURE_STEP_TYPE =
            ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("anatomica", "procedure_step_type"));

    /** Custom effect action types ({@code anatomica:effect_type}). */
    public static final ResourceKey<Registry<EffectType>> EFFECT_TYPE =
            ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("anatomica", "effect_type"));

    private AnatomicaRegistries() {}
}
