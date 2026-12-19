package io.github.danielosipov.anatomica.core.procedure;

import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.Objects;
import java.util.UUID;

/**
 * Addresses an installed implant instance by Instance ID or Slot Address (Spec 5).
 */
public sealed interface InstanceRef permits InstanceRef.ById, InstanceRef.BySlot {
    record ById(UUID instanceId) implements InstanceRef {
        public ById {
            Objects.requireNonNull(instanceId, "instanceId");
        }
    }

    record BySlot(SlotAddress slot) implements InstanceRef {
        public BySlot {
            Objects.requireNonNull(slot, "slot");
        }
    }
}
