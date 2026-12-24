package io.github.danielosipov.anatomica.internal.runtime;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.effect.EffectContext;
import io.github.danielosipov.anatomica.api.procedure.InstantProcedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureCause;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureRejectedException;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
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
        InstantProcedure op = AnatomicaApi.procedures().applyInstant(holder,
                action.steps().stream().map(step -> step(step, ctx)).toList(), sink(holder, action.sink()),
                ProcedureCause.EFFECT);
        ValidationResult check = op.validation();
        if (!check.isValid()) {
            refuse(holder, ctx, "errors " + codes(check.errors()));
            return;
        }
        if (!action.allowFatal() && check.isFatal()) {
            refuse(holder, ctx, "it would be fatal and \"allow_fatal\" is not set");
            return;
        }
        try {
            ValidationResult done = op.acknowledgeAll().apply();
            if (!done.isValid()) {
                refuse(holder, ctx, "errors " + codes(done.errors()));
            }
        } catch (ProcedureRejectedException ex) {
            refuse(holder, ctx, ex.getMessage());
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
