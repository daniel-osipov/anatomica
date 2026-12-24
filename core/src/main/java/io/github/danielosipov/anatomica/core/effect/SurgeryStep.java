package io.github.danielosipov.anatomica.core.effect;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.Objects;
import java.util.Optional;

/**
 * One step of an {@code anatomica:procedure} action (Spec 7.7). Only what a datapack can name ahead of time: steps that
 * need an Instance ID (maturation, extraction) and mod-defined steps are left to code.
 */
public sealed interface SurgeryStep {
    /** An implant item the action creates. */
    record ImplantInput(AnatomicaId implantId, Optional<String> variant) {
        public ImplantInput {
            Objects.requireNonNull(implantId, "implantId");
            Objects.requireNonNull(variant, "variant");
        }
    }

    record Remove(AnatomicaId part) implements SurgeryStep {
        public Remove {
            Objects.requireNonNull(part, "part");
        }
    }

    /** {@code implant} is empty for the holder's own natural part. */
    record Install(AnatomicaId part, Optional<ImplantInput> implant) implements SurgeryStep {
        public Install {
            Objects.requireNonNull(part, "part");
            Objects.requireNonNull(implant, "implant");
        }
    }

    /** {@code implant} is empty for the holder's own natural part. */
    record Replace(AnatomicaId part, Optional<ImplantInput> implant) implements SurgeryStep {
        public Replace {
            Objects.requireNonNull(part, "part");
            Objects.requireNonNull(implant, "implant");
        }
    }

    record AddExtension(SlotAddress slot, ImplantInput implant) implements SurgeryStep {
        public AddExtension {
            Objects.requireNonNull(slot, "slot");
            Objects.requireNonNull(implant, "implant");
        }
    }

    record RemoveExtension(SlotAddress slot) implements SurgeryStep {
        public RemoveExtension {
            Objects.requireNonNull(slot, "slot");
        }
    }

    /** Removes the extension whose effect runs the action, whatever slot it is in. */
    record RemoveSelf() implements SurgeryStep {}

    record AddMarker(AnatomicaId marker, Optional<AnatomicaId> part, String payload) implements SurgeryStep {
        public AddMarker {
            Objects.requireNonNull(marker, "marker");
            Objects.requireNonNull(part, "part");
            Objects.requireNonNull(payload, "payload");
        }
    }

    record RemoveMarker(AnatomicaId marker, Optional<AnatomicaId> part) implements SurgeryStep {
        public RemoveMarker {
            Objects.requireNonNull(marker, "marker");
            Objects.requireNonNull(part, "part");
        }
    }
}
