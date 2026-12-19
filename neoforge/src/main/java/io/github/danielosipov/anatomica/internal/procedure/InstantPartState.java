package io.github.danielosipov.anatomica.internal.procedure;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.PartState;
import io.github.danielosipov.anatomica.api.body.PartView;
import io.github.danielosipov.anatomica.api.procedure.InstantProcedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureCause;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureRejectedException;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.content.ItemServiceImpl;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * {@code /anatomica set} (Spec 19.1): reaches a {@code natural} or {@code missing} part state through an instant
 * procedure, so the body lock, cascade and procedure events apply as for any other anatomy change (Spec 17.1).
 * Whatever the procedure removes is discarded; restored parts are the patient's own.
 */
public final class InstantPartState {
    private InstantPartState() {}

    /**
     * Sets {@code partId} of {@code patient} to {@code target}. Returns the procedure's result; a part already in
     * {@code target} (natural parts: the patient's own) is a valid no-op.
     *
     * @throws ProcedureRejectedException if the procedure cannot start (body locked, Start cancelled)
     */
    public static ValidationResult set(Entity patient, ResourceLocation partId, PartState target) {
        Objects.requireNonNull(patient, "patient");
        Objects.requireNonNull(partId, "partId");
        if (target == PartState.REPLACED) {
            throw new IllegalArgumentException("set only reaches natural or missing; install a replacement instead");
        }
        PartView current = AnatomicaApi.body(patient).orElseThrow(() -> new IllegalArgumentException(
                "Entity has no body: " + patient)).part(partId).orElseThrow(() -> new IllegalArgumentException(
                "Unknown body part '" + partId + "'"));
        boolean replaceable = AnatomicaRuntime.body().serverDataPack().schema().part(IdConvert.toCore(partId))
                .map(PartDefinition::replaceable).orElse(false);
        List<ProcedureStep> steps = steps(current, replaceable, target);
        if (steps.isEmpty()) {
            return new ValidationResult(List.of());
        }
        return applyCommand(patient, steps);
    }

    /** Runs {@code steps} as an operator command: every warning is accepted and removed items are destroyed. */
    static ValidationResult applyCommand(Entity patient, List<ProcedureStep> steps) {
        InstantProcedure op = AnatomicaApi.procedures().applyInstant(patient, steps, ProcedureItemSink.CONSUME,
                ProcedureCause.COMMAND);
        return op.validation().isValid() ? op.acknowledgeAll().apply() : op.validation();
    }

    /** The steps that bring {@code current} to {@code target} (natural: the patient's own part). */
    static List<ProcedureStep> steps(PartView current, boolean replaceable, PartState target) {
        ResourceLocation part = current.partId();
        List<ProcedureStep> steps = new ArrayList<>();
        if (target == PartState.MISSING) {
            if (!current.isMissing()) {
                steps.add(ProcedureStep.remove(part));
            }
            return steps;
        }
        boolean own = current.isNatural() && current.origin().filter(PartOrigin.Self.class::isInstance).isPresent();
        if (own) {
            return steps;
        }
        if (current.isMissing()) {
            steps.add(ProcedureStep.install(ownPart(part), part));
        } else if (replaceable) {
            steps.add(ProcedureStep.replace(ownPart(part), part));
        } else {
            steps.add(ProcedureStep.remove(part));
            steps.add(ProcedureStep.install(ownPart(part), part));
        }
        return steps;
    }

    private static ItemStack ownPart(ResourceLocation part) {
        return ItemServiceImpl.INSTANCE.createBodyPart(part, new PartOrigin.Self());
    }
}
