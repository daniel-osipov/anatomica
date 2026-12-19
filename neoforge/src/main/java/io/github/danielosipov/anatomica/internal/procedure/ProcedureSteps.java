package io.github.danielosipov.anatomica.internal.procedure;

import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.procedure.InstanceRef;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import io.github.danielosipov.anatomica.internal.content.BodyItems;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;

/** Translates API {@link ProcedureStep}s into the core's steps. */
final class ProcedureSteps {
    private ProcedureSteps() {}

    /** The items {@code step} puts into the body. */
    static List<ItemStack> inputs(ProcedureStep step) {
        return switch (step) {
            case ProcedureStep.Install s -> List.of(s.item());
            case ProcedureStep.Replace s -> List.of(s.item());
            case ProcedureStep.AddExtension s -> List.of(s.item());
            case ProcedureStep.Custom s -> s.inputs();
            default -> List.of();
        };
    }

    /** Converts an API step; empty if its item cannot become the payload the step needs. */
    static Optional<io.github.danielosipov.anatomica.core.procedure.ProcedureStep> toCore(ProcedureStep step, BodyItems items) {
        return switch (step) {
            case ProcedureStep.Install s -> items.toPayload(s.item()).map(p ->
                    new io.github.danielosipov.anatomica.core.procedure.ProcedureStep.Install(
                            p, IdConvert.toCore(s.part()), s.instanceId()));
            case ProcedureStep.Replace s -> items.toPayload(s.item()).map(p ->
                    new io.github.danielosipov.anatomica.core.procedure.ProcedureStep.Replace(
                            p, IdConvert.toCore(s.part()), s.instanceId()));
            case ProcedureStep.AddExtension s -> items.toPayload(s.item())
                    .flatMap(p -> p instanceof ItemPayload.Implant implant ? Optional.of(implant) : Optional.empty())
                    .map(implant -> new io.github.danielosipov.anatomica.core.procedure.ProcedureStep.AddExtension(
                            implant, SlotAddress.parse(s.slot().toString()), s.instanceId()));
            case ProcedureStep.Remove s -> Optional.of(new io.github.danielosipov.anatomica.core.procedure.ProcedureStep.Remove(
                    IdConvert.toCore(s.part())));
            case ProcedureStep.RemoveExtension s -> Optional.of(
                    new io.github.danielosipov.anatomica.core.procedure.ProcedureStep.RemoveExtension(
                            s.instanceId().<InstanceRef>map(InstanceRef.ById::new)
                                    .orElseGet(() -> new InstanceRef.BySlot(SlotAddress.parse(s.slot().orElseThrow().toString())))));
            case ProcedureStep.AddMarker s -> Optional.of(new io.github.danielosipov.anatomica.core.procedure.ProcedureStep.AddMarker(
                    IdConvert.toCore(s.marker()), s.part().map(IdConvert::toCore), s.payload()));
            case ProcedureStep.RemoveMarker s -> Optional.of(
                    new io.github.danielosipov.anatomica.core.procedure.ProcedureStep.RemoveMarker(
                            IdConvert.toCore(s.marker()), s.part().map(IdConvert::toCore)));
            case ProcedureStep.Custom s -> {
                List<ItemPayload> inputs = new ArrayList<>();
                for (ItemStack input : s.inputs()) {
                    Optional<ItemPayload> p = items.toPayload(input);
                    if (p.isEmpty()) {
                        yield Optional.empty();
                    }
                    inputs.add(p.get());
                }
                yield Optional.of(new io.github.danielosipov.anatomica.core.procedure.ProcedureStep.Custom(
                        IdConvert.toCore(s.type()), s.params(), inputs));
            }
            case ProcedureStep.ResetMaturation s -> Optional.of(
                    new io.github.danielosipov.anatomica.core.procedure.ProcedureStep.ResetMaturation(
                            new InstanceRef.ById(s.instanceId()), s.counter()));
            case ProcedureStep.Extract s -> Optional.of(
                    new io.github.danielosipov.anatomica.core.procedure.ProcedureStep.Extract(
                            new InstanceRef.ById(s.instanceId()), s.counter()));
        };
    }
}
