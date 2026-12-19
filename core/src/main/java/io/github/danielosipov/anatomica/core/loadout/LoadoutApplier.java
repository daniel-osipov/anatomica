package io.github.danielosipov.anatomica.core.loadout;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantCarry;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import io.github.danielosipov.anatomica.core.procedure.ProcedureEngine;
import io.github.danielosipov.anatomica.core.procedure.ProcedurePlan;
import io.github.danielosipov.anatomica.core.procedure.ProcedureResult;
import io.github.danielosipov.anatomica.core.procedure.ProcedureStep;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Builds a body from a {@link Loadout}: a natural body, then missing parts, replacements and extensions, each entry as
 * its own procedure. So slots and install conditions hold as they do for players, and an entry that does not fit is
 * left out without losing the rest.
 */
public final class LoadoutApplier {
    private final AnatomicaDataPack pack;
    private final ProcedureEngine engine;
    private final UUID ownerId;
    private final BodyClock clock;
    private final Supplier<UUID> instanceIds;
    private final Consumer<String> skipped;
    private BodyState body = BodyState.empty();

    private LoadoutApplier(AnatomicaDataPack pack, UUID ownerId, BodyClock clock, Supplier<UUID> instanceIds,
            Consumer<String> skipped) {
        this.pack = pack;
        this.engine = new ProcedureEngine(pack);
        this.ownerId = ownerId;
        this.clock = clock;
        this.instanceIds = instanceIds;
        this.skipped = skipped;
    }

    /**
     * @param instanceIds a fresh Instance ID per call
     * @param skipped receives why an entry was left out
     */
    public static BodyState apply(AnatomicaDataPack pack, UUID ownerId, Loadout loadout, BodyClock clock,
            Supplier<UUID> instanceIds, Consumer<String> skipped) {
        LoadoutApplier applier = new LoadoutApplier(pack, ownerId, clock, instanceIds, skipped);
        loadout.missing().forEach(part -> applier.commit(new ProcedureStep.Remove(part), "missing part " + part));
        applier.install(loadout.implants(), ImplantKind.REPLACEMENT);
        applier.install(loadout.implants(), ImplantKind.EXTENSION);
        return applier.body;
    }

    private void install(List<ImplantEntry> entries, ImplantKind kind) {
        for (ImplantEntry entry : entries) {
            Optional<ImplantDefinition> def = pack.implant(entry.implantId());
            if (def.isEmpty() || !def.get().hasVariant(entry.variant())) {
                if (kind == ImplantKind.REPLACEMENT) { // report it in one of the two passes only
                    skipped.accept("implant " + describe(entry) + " is unknown");
                }
            } else if (def.get().kind() == kind) {
                ItemPayload.Implant item = new ItemPayload.Implant(entry.implantId(), entry.variant(), Optional.empty(),
                        Optional.empty(), ImplantCarry.EMPTY);
                if (kind == ImplantKind.REPLACEMENT) {
                    replace(entry, def.get(), item);
                } else {
                    extend(entry, def.get().variant(entry.variant()), item);
                }
            }
        }
    }

    private void replace(ImplantEntry entry, ImplantDefinition def, ItemPayload.Implant item) {
        if (entry.slot().isPresent()) {
            skipped.accept("implant " + describe(entry) + " is a replacement and needs a part instead of a slot");
            return;
        }
        Optional<AnatomicaId> part = entry.part().or(() -> pack.schema().parts().keySet().stream()
                .filter(def.targets()::contains).filter(p -> state(p) != CorePartState.REPLACED).findFirst());
        if (part.isEmpty() || state(part.get()) == CorePartState.REPLACED) {
            skipped.accept("implant " + describe(entry) + " has no part left to replace");
            return;
        }
        commit(state(part.get()) == CorePartState.MISSING
                ? new ProcedureStep.Install(item, part.get(), instanceIds.get())
                : new ProcedureStep.Replace(item, part.get(), instanceIds.get()), "implant " + describe(entry));
    }

    private void extend(ImplantEntry entry, ImplantDefinition def, ItemPayload.Implant item) {
        if (entry.part().isPresent()) {
            skipped.accept("implant " + describe(entry) + " is an extension and needs a slot instead of a part");
            return;
        }
        Optional<SlotAddress> slot = entry.slot().map(SlotAddress.class::cast)
                .or(() -> FreeSlots.first(evaluated(), def));
        if (slot.isEmpty()) {
            skipped.accept("implant " + describe(entry) + " has no free slot");
            return;
        }
        commit(new ProcedureStep.AddExtension(item, slot.get(), instanceIds.get()), "implant " + describe(entry));
    }

    private void commit(ProcedureStep step, String what) {
        ProcedureResult result = engine.commit(body, ownerId, new ProcedurePlan(List.of(step)), false, clock);
        body = result.state();
        if (!result.ok()) {
            skipped.accept(what + ": " + result.errorCodes());
        }
    }

    private CorePartState state(AnatomicaId part) {
        return evaluated().part(part).map(p -> p.state()).orElse(CorePartState.NATURAL);
    }

    private EvaluatedBody evaluated() {
        return BodyEvaluator.evaluate(body, pack, ownerId);
    }

    private static String describe(ImplantEntry entry) {
        return entry.implantId() + entry.variant().map(v -> " (" + v + ")").orElse("");
    }
}
