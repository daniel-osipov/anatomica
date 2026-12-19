package io.github.danielosipov.anatomica.core.procedure;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.implant.ImplantCarry;
import io.github.danielosipov.anatomica.core.implant.StoredItem;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import java.util.Objects;
import java.util.Optional;

/**
 * Platform-neutral description of an item entering or leaving a body during a procedure.
 */
public sealed interface ItemPayload permits ItemPayload.Implant, ItemPayload.NaturalPart, ItemPayload.Item {
    /**
     * An implant in its {@code variant} (Spec 5.1); {@code item} is the whole source item and {@code carry}
     * the instance state that travels with it (Spec 15.1).
     */
    record Implant(AnatomicaId implantId, Optional<String> variant, Optional<OriginRecord> origin,
            Optional<StoredItem> item, ImplantCarry carry) implements ItemPayload {
        public Implant {
            Objects.requireNonNull(implantId, "implantId");
            Objects.requireNonNull(variant, "variant");
            Objects.requireNonNull(origin, "origin");
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(carry, "carry");
        }

        /** The base variant without a source item or carried state. */
        public Implant(AnatomicaId implantId, Optional<OriginRecord> origin) {
            this(implantId, Optional.empty(), origin, Optional.empty(), ImplantCarry.EMPTY);
        }
    }

    /** A natural body part; its side follows from the part definition. */
    record NaturalPart(AnatomicaId partId, OriginRecord origin) implements ItemPayload {
        public NaturalPart {
            Objects.requireNonNull(partId, "partId");
            Objects.requireNonNull(origin, "origin");
        }
    }

    /** A plain item stack, for example the output of a maturation {@code extract} step. */
    record Item(AnatomicaId itemId, int count) implements ItemPayload {
        public Item {
            Objects.requireNonNull(itemId, "itemId");
            if (count <= 0) {
                throw new IllegalArgumentException("count must be > 0");
            }
        }
    }
}
