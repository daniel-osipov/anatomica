package io.github.danielosipov.anatomica.api.body;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/**
 * Where an implant instance sits on a body.
 *
 * <p>The canonical string forms are {@code <part_id>} for a replacement target, {@code <part_id>#<slot>} for a slot
 * on a natural part or region, and {@code <instance_uuid>#<slot>} for a slot provided by an installed implant.
 */
public sealed interface SlotAddress permits SlotAddress.PartTarget, SlotAddress.PartSlot, SlotAddress.ImplantSlot {

    /**
     * The part a replacement implant replaces.
     *
     * @param partId the replaced body part
     */
    record PartTarget(ResourceLocation partId) implements SlotAddress {
        /**
         * Validates record invariants.
         */
        public PartTarget {
            Objects.requireNonNull(partId, "partId");
        }

        @Override
        public String toString() {
            return partId.toString();
        }
    }

    /**
     * A slot defined on a natural body part or region.
     *
     * @param partId the part or region holding the slot
     * @param slotId the slot identifier within that part
     */
    record PartSlot(ResourceLocation partId, String slotId) implements SlotAddress {
        /**
         * Validates record invariants.
         */
        public PartSlot {
            Objects.requireNonNull(partId, "partId");
            Objects.requireNonNull(slotId, "slotId");
        }

        @Override
        public String toString() {
            return partId + "#" + slotId;
        }
    }

    /**
     * A slot provided by an installed implant instance.
     *
     * @param hostInstanceId the Instance ID of the implant providing the slot
     * @param slotId the slot identifier within that implant
     */
    record ImplantSlot(UUID hostInstanceId, String slotId) implements SlotAddress {
        /**
         * Validates record invariants.
         */
        public ImplantSlot {
            Objects.requireNonNull(hostInstanceId, "hostInstanceId");
            Objects.requireNonNull(slotId, "slotId");
        }

        @Override
        public String toString() {
            return hostInstanceId + "#" + slotId;
        }
    }

    /**
     * The address of a body part itself, where replacements go.
     *
     * @param partId the body part
     * @return the address
     */
    static PartTarget part(ResourceLocation partId) {
        return new PartTarget(partId);
    }

    /**
     * The address of a slot on a body part.
     *
     * @param partId the part or region holding the slot
     * @param slotId the slot identifier within that part
     * @return the address
     */
    static PartSlot partSlot(ResourceLocation partId, String slotId) {
        return new PartSlot(partId, slotId);
    }

    /**
     * The address of a slot that an installed implant provides.
     *
     * @param hostInstanceId the Instance ID of that implant
     * @param slotId the slot identifier within that implant
     * @return the address
     */
    static ImplantSlot implantSlot(UUID hostInstanceId, String slotId) {
        return new ImplantSlot(hostInstanceId, slotId);
    }

    /**
     * Parses the canonical string form.
     *
     * @param raw the address string
     * @return the parsed address
     * @throws IllegalArgumentException if {@code raw} is malformed
     */
    static SlotAddress parse(String raw) {
        Objects.requireNonNull(raw, "raw");
        int hash = raw.indexOf('#');
        if (hash < 0) {
            return new PartTarget(ResourceLocation.parse(raw));
        }
        if (hash == raw.length() - 1 || raw.indexOf('#', hash + 1) >= 0) {
            throw new IllegalArgumentException("Malformed slot address '" + raw + "'");
        }
        String owner = raw.substring(0, hash);
        String slot = raw.substring(hash + 1);
        if (owner.indexOf(':') >= 0) {
            return new PartSlot(ResourceLocation.parse(owner), slot);
        }
        return new ImplantSlot(UUID.fromString(owner), slot);
    }
}
