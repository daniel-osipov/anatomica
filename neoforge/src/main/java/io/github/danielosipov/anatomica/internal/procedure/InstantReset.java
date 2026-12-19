package io.github.danielosipov.anatomica.internal.procedure;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.PartState;
import io.github.danielosipov.anatomica.api.procedure.ProcedureRejectedException;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.procedure.InstanceRef;
import io.github.danielosipov.anatomica.core.procedure.ProcedureEngine;
import io.github.danielosipov.anatomica.core.procedure.ProcedurePlan;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeClocks;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /anatomica reset} (Spec 19.1): one instant procedure that restores a natural self-origin body. Every implant
 * is destroyed (nothing is returned, so nothing is duplicated); markers stay unless asked otherwise. Afterwards pools
 * and grace timers are cleared.
 */
public final class InstantReset {
    private InstantReset() {}

    /**
     * @param markers whether body and part markers are removed too
     * @throws ProcedureRejectedException if the procedure cannot start (body locked, Start cancelled)
     */
    public static ValidationResult reset(ServerPlayer patient, boolean markers) {
        Objects.requireNonNull(patient, "patient");
        AnatomicaDataPack pack = AnatomicaRuntime.body().serverDataPack();
        BodyState body = patient.getData(BodyAttachments.BODY);
        BodyView view = AnatomicaApi.body(patient).orElseThrow();

        List<ProcedureStep> steps = new ArrayList<>(extensionRemovals(pack, body, patient));
        for (PartDefinition part : pack.schema().parts().values()) {
            view.part(IdConvert.toMc(part.id())).ifPresent(current ->
                    steps.addAll(InstantPartState.steps(current, part.replaceable(), PartState.NATURAL)));
        }
        if (markers) {
            body.markers().keySet().forEach(marker ->
                    steps.add(new ProcedureStep.RemoveMarker(IdConvert.toMc(marker), Optional.empty())));
            body.parts().forEach((partId, record) -> record.markers().keySet().forEach(marker ->
                    steps.add(new ProcedureStep.RemoveMarker(IdConvert.toMc(marker),
                            Optional.of(IdConvert.toMc(partId))))));
        }

        ValidationResult result = new ValidationResult(List.of());
        if (!steps.isEmpty()) {
            result = InstantPartState.applyCommand(patient, steps);
            if (!result.isValid()) {
                return result;
            }
        }
        BodyState after = patient.getData(BodyAttachments.BODY);
        if (!after.resources().isEmpty() || !after.graceTimers().isEmpty()) {
            AnatomicaRuntime.body().commitRuntime(patient, after.withResources(Map.of()).withGraceTimers(Map.of()));
        }
        return result;
    }

    /**
     * Removal steps for every top-level extension; extensions in an implant's slot cascade with their host (an
     * extension here, a replacement in the part steps). An extension that an earlier removal cascades away anyway (a
     * failed condition) gets no step of its own.
     */
    private static List<ProcedureStep> extensionRemovals(AnatomicaDataPack pack, BodyState body, ServerPlayer patient) {
        ProcedureEngine engine = new ProcedureEngine(pack);
        BodyClock clock = RuntimeClocks.of(patient);
        BodyState simulated = body;
        List<ProcedureStep> out = new ArrayList<>();
        for (ImplantInstanceRecord inst : body.implants().values()) {
            if (inst.kind() != ImplantKind.EXTENSION || nested(inst)
                    || !simulated.implants().containsKey(inst.instanceId())) {
                continue;
            }
            simulated = engine.validate(simulated, patient.getUUID(), new ProcedurePlan(List.of(
                    new io.github.danielosipov.anatomica.core.procedure.ProcedureStep.RemoveExtension(
                            new InstanceRef.ById(inst.instanceId())))), false, clock).state();
            out.add(ProcedureStep.removeExtension(inst.instanceId()));
        }
        return out;
    }

    /** Whether {@code inst} sits in another implant's slot; a malformed address counts as top level. */
    private static boolean nested(ImplantInstanceRecord inst) {
        try {
            return SlotAddress.parse(inst.slotAddress()) instanceof SlotAddress.ImplantSlot;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
