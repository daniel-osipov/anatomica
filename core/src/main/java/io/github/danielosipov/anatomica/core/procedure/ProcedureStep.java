package io.github.danielosipov.anatomica.core.procedure;

import java.util.List;
import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Built-in procedure steps (Spec 7.2). Steps that may create an implant instance carry its Instance ID,
 * assigned when the plan is built, so later steps can address slots it provides.
 */
public sealed interface ProcedureStep {
    /** Puts a natural part or replacement onto a {@code missing} part. */
    record Install(ItemPayload item, AnatomicaId part, UUID instanceId) implements ProcedureStep {
        public Install {
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(part, "part");
            Objects.requireNonNull(instanceId, "instanceId");
        }
    }

    /** Swaps a {@code natural} or {@code replaced} part for a natural part or replacement. */
    record Replace(ItemPayload item, AnatomicaId part, UUID instanceId) implements ProcedureStep {
        public Replace {
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(part, "part");
            Objects.requireNonNull(instanceId, "instanceId");
        }
    }

    /** Leaves a part {@code missing}, emitting the natural part or its replacement. */
    record Remove(AnatomicaId part) implements ProcedureStep {
        public Remove {
            Objects.requireNonNull(part, "part");
        }
    }

    record AddExtension(ItemPayload.Implant item, SlotAddress slot, UUID instanceId) implements ProcedureStep {
        public AddExtension {
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(slot, "slot");
            Objects.requireNonNull(instanceId, "instanceId");
        }
    }

    record RemoveExtension(InstanceRef target) implements ProcedureStep {
        public RemoveExtension {
            Objects.requireNonNull(target, "target");
        }
    }

    /** Adds or overwrites a marker on the body ({@code part} empty) or on a part. */
    record AddMarker(AnatomicaId marker, Optional<AnatomicaId> part, String payload) implements ProcedureStep {
        public AddMarker {
            Objects.requireNonNull(marker, "marker");
            Objects.requireNonNull(part, "part");
            Objects.requireNonNull(payload, "payload");
        }
    }

    record RemoveMarker(AnatomicaId marker, Optional<AnatomicaId> part) implements ProcedureStep {
        public RemoveMarker {
            Objects.requireNonNull(marker, "marker");
            Objects.requireNonNull(part, "part");
        }
    }

    /** Resets maturation counter {@code counter} of the addressed instance (Spec 7.2). */
    record ResetMaturation(InstanceRef target, String counter) implements ProcedureStep {
        public ResetMaturation {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(counter, "counter");
        }
    }

    /**
     * Harvests the matured output of counter {@code counter} from the addressed instance, which stays installed
     * (Spec 7.2).
     */
    record Extract(InstanceRef target, String counter) implements ProcedureStep {
        public Extract {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(counter, "counter");
        }
    }

    /**
     * A step of a mod-registered type; {@code inputs} are the items it may install, taken from the source.
     */
    record Custom(AnatomicaId type, JsonObject params, List<ItemPayload> inputs) implements ProcedureStep {
        public Custom {
            Objects.requireNonNull(type, "type");
            params = Objects.requireNonNull(params, "params").deepCopy();
            inputs = List.copyOf(inputs);
        }

        @Override
        public JsonObject params() {
            return params.deepCopy();
        }
    }
}
