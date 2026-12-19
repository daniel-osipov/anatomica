package io.github.danielosipov.anatomica.core.implant;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Where an implant instance sits on a body (Spec 5), persisted as the Storage v1 {@code slot_address} string.
 *
 * <ul>
 *   <li>{@code <part_id>}: replacement target part</li>
 *   <li>{@code <part_id>#<slot>}: slot on a natural part or region</li>
 *   <li>{@code <instance_uuid>#<slot>}: slot provided by an installed implant instance</li>
 * </ul>
 */
public sealed interface SlotAddress permits SlotAddress.PartTarget, SlotAddress.PartSlot, SlotAddress.ImplantSlot {
    Pattern SLOT_ID_PATTERN = Pattern.compile("[a-z0-9_./-]+");
    char SEPARATOR = '#';

    record PartTarget(AnatomicaId partId) implements SlotAddress {
        public PartTarget {
            Objects.requireNonNull(partId, "partId");
        }

        @Override
        public String toString() {
            return partId.toString();
        }
    }

    record PartSlot(AnatomicaId partId, String slotId) implements SlotAddress {
        public PartSlot {
            Objects.requireNonNull(partId, "partId");
            requireSlotId(slotId);
        }

        @Override
        public String toString() {
            return partId.toString() + SEPARATOR + slotId;
        }
    }

    record ImplantSlot(UUID hostInstanceId, String slotId) implements SlotAddress {
        public ImplantSlot {
            Objects.requireNonNull(hostInstanceId, "hostInstanceId");
            requireSlotId(slotId);
        }

        @Override
        public String toString() {
            return hostInstanceId.toString() + SEPARATOR + slotId;
        }
    }

    /**
     * Parses the canonical string form.
     *
     * @throws IllegalArgumentException if {@code raw} is malformed
     */
    static SlotAddress parse(String raw) {
        Objects.requireNonNull(raw, "raw");
        int hash = raw.indexOf(SEPARATOR);
        if (hash < 0) {
            return new PartTarget(AnatomicaId.parse(raw));
        }
        if (raw.indexOf(SEPARATOR, hash + 1) >= 0) {
            throw new IllegalArgumentException("Slot address has more than one '#': '" + raw + "'");
        }
        String owner = raw.substring(0, hash);
        String slot = raw.substring(hash + 1);
        if (owner.indexOf(':') >= 0) {
            return new PartSlot(AnatomicaId.parse(owner), slot);
        }
        UUID host;
        try {
            host = UUID.fromString(owner);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Slot address owner is neither a part ID nor a UUID: '" + raw + "'", ex);
        }
        return new ImplantSlot(host, slot);
    }

    private static void requireSlotId(String slotId) {
        Objects.requireNonNull(slotId, "slotId");
        if (!SLOT_ID_PATTERN.matcher(slotId).matches()) {
            throw new IllegalArgumentException("Invalid slot id '" + slotId + "'");
        }
    }
}
