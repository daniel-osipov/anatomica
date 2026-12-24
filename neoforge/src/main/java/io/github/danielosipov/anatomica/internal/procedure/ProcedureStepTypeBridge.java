package io.github.danielosipov.anatomica.internal.procedure;

import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStepType;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.procedure.CustomStepExpander;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.content.AnatomicaContent;
import io.github.danielosipov.anatomica.internal.content.BodyItems;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.storage.BodyApiImpl;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;

/**
 * Adapts every {@link ProcedureStepType} in {@code anatomica:procedure_step_type} to a core
 * {@link CustomStepExpander} for one evaluation.
 */
final class ProcedureStepTypeBridge {
    private ProcedureStepTypeBridge() {}

    /**
     * @param stacks the declared input stacks of the plan's custom steps, by payload, so expanders see the real items
     * @param items translates the items of expanded steps for the patient's body
     */
    static Map<AnatomicaId, CustomStepExpander> expanders(
            Map<ItemPayload, ItemStack> stacks,
            BodyItems items
    ) {
        Map<AnatomicaId, CustomStepExpander> out = new HashMap<>();
        for (Map.Entry<ResourceKey<ProcedureStepType>, ProcedureStepType> entry
                : AnatomicaContent.PROCEDURE_STEP_TYPES.entrySet()) {
            ProcedureStepType type = entry.getValue();
            out.put(IdConvert.toCore(entry.getKey().location()), (params, body, state, inputs) -> {
                var view = BodyApiImpl.fullView(body, state.implants().values(),
                        AnatomicaRuntime.body().serverDataPack(), BodyApiImpl.RuntimeInputs.none());
                ProcedureStepType.Expansion expansion = type.expand(params.deepCopy(), view,
                        inputs.stream().map(p -> stacks.get(p).copy()).toList());
                if (expansion.rejection().isPresent()) {
                    ProcedureStepType.Rejection r = expansion.rejection().get();
                    return CustomStepExpander.Expansion.rejected(r.code(), r.args());
                }
                List<io.github.danielosipov.anatomica.core.procedure.ProcedureStep> steps = new ArrayList<>();
                for (ProcedureStep step : expansion.steps()) {
                    Optional<io.github.danielosipov.anatomica.core.procedure.ProcedureStep> core =
                            ProcedureSteps.toCore(step, items);
                    if (core.isEmpty()) {
                        return CustomStepExpander.Expansion.rejected(ProcedureServiceImpl.INVALID_ITEM,
                                List.of(step.getClass().getSimpleName()));
                    }
                    steps.add(core.get());
                }
                return CustomStepExpander.Expansion.of(steps);
            });
        }
        return out;
    }
}
