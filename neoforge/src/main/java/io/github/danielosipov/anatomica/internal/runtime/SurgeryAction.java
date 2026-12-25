package io.github.danielosipov.anatomica.internal.runtime;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.effect.EffectContext;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureCause;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureOutcome;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import io.github.danielosipov.anatomica.api.procedure.WarningPolicy;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.effect.EffectAction;
import io.github.danielosipov.anatomica.core.effect.SurgeryStep;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.content.ItemServiceImpl;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.procedure.ProcedureServiceImpl;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Runs {@code anatomica:procedure} (Spec 7.7). A refused or invalid procedure changes nothing and is only logged at
 * debug level, because a hook may fire every tick.
 */
final class SurgeryAction {
    private SurgeryAction() {}

    static void run(ServerPlayer holder, EffectContext ctx, EffectAction.Procedure action) {
        if (EffectHookDispatcher.inLifecycle(holder)) {
            refuse(holder, ctx, "lifecycle hooks cannot run procedures");
            return;
        }
        if (ProcedureServiceImpl.INSTANCE.isLocked(holder.getUUID())) {
            refuse(holder, ctx, "the body is locked by a running procedure");
            return;
        }
        if (ctx.instanceId().isEmpty() && action.steps().contains(new SurgeryStep.RemoveSelf())) {
            refuse(holder, ctx, "only an implant can remove itself");
            return;
        }
        Procedure procedure = Procedure.builder(holder)
                .source(ProcedureServiceImpl.CREATIVE_SOURCE)
                .sink(sink(holder, action.sink()))
                .steps(action.steps().stream().map(step -> step(step, ctx)).toList())
                .cause(ProcedureCause.EFFECT)
                .build();
        ProcedureOutcome outcome = AnatomicaApi.procedures().perform(procedure,
                action.allowFatal() ? WarningPolicy.ACCEPT_ALL : WarningPolicy.REJECT_FATAL);
        if (!outcome.applied()) {
            refuse(holder, ctx, outcome.status() + " " + codes(outcome.validation().messages()));
        }
    }

    private static void refuse(ServerPlayer holder, EffectContext ctx, String reason) {
        AnatomicaMod.LOGGER.debug("Procedure action ({}) of {} refused for {}: {}", ctx.trigger(),
                ctx.implantId().map(Object::toString).orElse("a tier or deficit"), holder.getGameProfile().getName(),
                reason);
    }

    private static List<String> codes(List<ValidationMessage> messages) {
        return messages.stream().map(ValidationMessage::code).toList();
    }

    private static ProcedureItemSink sink(ServerPlayer holder, EffectAction.Sink sink) {
        return switch (sink) {
            case DROP -> ProcedureItemSink.dropAt(holder.level(), holder.position());
            case CONSUME -> ProcedureItemSink.CONSUME;
            case INVENTORY -> AnatomicaApi.procedures().inventorySink(holder);
        };
    }

    private static ProcedureStep step(SurgeryStep step, EffectContext ctx) {
        return switch (step) {
            case SurgeryStep.Remove s -> ProcedureStep.remove(IdConvert.toMc(s.part()));
            case SurgeryStep.Install s -> ProcedureStep.install(partItem(s.part(), s.implant()),
                    IdConvert.toMc(s.part()));
            case SurgeryStep.Replace s -> ProcedureStep.replace(partItem(s.part(), s.implant()),
                    IdConvert.toMc(s.part()));
            case SurgeryStep.AddExtension s -> ProcedureStep.addExtension(implantItem(s.implant()),
                    SlotAddress.parse(s.slot().toString()));
            case SurgeryStep.RemoveExtension s -> ProcedureStep.removeExtension(SlotAddress.parse(s.slot().toString()));
            case SurgeryStep.RemoveSelf s -> ProcedureStep.removeExtension(ctx.instanceId().orElseThrow());
            case SurgeryStep.AddMarker s -> new ProcedureStep.AddMarker(IdConvert.toMc(s.marker()),
                    s.part().map(IdConvert::toMc), s.payload());
            case SurgeryStep.RemoveMarker s -> new ProcedureStep.RemoveMarker(IdConvert.toMc(s.marker()),
                    s.part().map(IdConvert::toMc));
        };
    }

    private static ItemStack partItem(AnatomicaId part, Optional<SurgeryStep.ImplantInput> implant) {
        return implant.map(SurgeryAction::implantItem).orElseGet(() ->
                AnatomicaApi.items().createBodyPart(IdConvert.toMc(part), new PartOrigin.Self()));
    }

    private static ItemStack implantItem(SurgeryStep.ImplantInput implant) {
        return ItemServiceImpl.INSTANCE.createImplant(IdConvert.toMc(implant.implantId()), implant.variant());
    }
}
