package io.github.danielosipov.anatomica.api.procedure;

import io.github.danielosipov.anatomica.api.body.SlotAddress;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * One step of a procedure. Steps that may create an implant instance carry its future Instance ID, so a later
 * step in the same procedure can target a slot that implant provides.
 */
public sealed interface ProcedureStep {

    /**
     * Puts a natural body part item or a replacement implant onto a missing part.
     *
     * @param item the part or implant item, taken from the source on completion
     * @param part the missing body part
     * @param instanceId the Instance ID a replacement implant will receive
     */
    record Install(ItemStack item, ResourceLocation part, UUID instanceId) implements ProcedureStep {
        /**
         * Validates record invariants and copies the stack.
         */
        public Install {
            item = Objects.requireNonNull(item, "item").copyWithCount(1);
            Objects.requireNonNull(part, "part");
            Objects.requireNonNull(instanceId, "instanceId");
        }
    }

    /**
     * Swaps a natural or replaced part for a natural body part item or a replacement implant.
     *
     * @param item the part or implant item, taken from the source on completion
     * @param part the body part to replace
     * @param instanceId the Instance ID a replacement implant will receive
     */
    record Replace(ItemStack item, ResourceLocation part, UUID instanceId) implements ProcedureStep {
        /**
         * Validates record invariants and copies the stack.
         */
        public Replace {
            item = Objects.requireNonNull(item, "item").copyWithCount(1);
            Objects.requireNonNull(part, "part");
            Objects.requireNonNull(instanceId, "instanceId");
        }
    }

    /**
     * Removes a part, leaving it missing; the natural part or its replacement goes to the sink.
     *
     * @param part the body part to remove
     */
    record Remove(ResourceLocation part) implements ProcedureStep {
        /**
         * Validates record invariants.
         */
        public Remove {
            Objects.requireNonNull(part, "part");
        }
    }

    /**
     * Installs an extension implant into a slot.
     *
     * @param item the implant item, taken from the source on completion
     * @param slot the target slot
     * @param instanceId the Instance ID the new instance will receive
     */
    record AddExtension(ItemStack item, SlotAddress slot, UUID instanceId) implements ProcedureStep {
        /**
         * Validates record invariants and copies the stack.
         */
        public AddExtension {
            item = Objects.requireNonNull(item, "item").copyWithCount(1);
            Objects.requireNonNull(slot, "slot");
            Objects.requireNonNull(instanceId, "instanceId");
        }
    }

    /**
     * Removes an installed extension, addressed by Instance ID or by slot.
     *
     * @param instanceId the Instance ID, if addressed by ID
     * @param slot the slot address, if addressed by slot
     */
    record RemoveExtension(Optional<UUID> instanceId, Optional<SlotAddress> slot) implements ProcedureStep {
        /**
         * Validates that exactly one of {@code instanceId} and {@code slot} is present.
         */
        public RemoveExtension {
            Objects.requireNonNull(instanceId, "instanceId");
            Objects.requireNonNull(slot, "slot");
            if (instanceId.isPresent() == slot.isPresent()) {
                throw new IllegalArgumentException("Address an extension by Instance ID or by slot, not both or neither");
            }
        }
    }

    /**
     * Adds or overwrites a marker on the body or on a part.
     *
     * @param marker the marker identifier
     * @param part the part to mark, or empty to mark the body
     * @param payload optional mod-defined payload (empty string for none)
     */
    record AddMarker(ResourceLocation marker, Optional<ResourceLocation> part, String payload) implements ProcedureStep {
        /**
         * Validates record invariants.
         */
        public AddMarker {
            Objects.requireNonNull(marker, "marker");
            Objects.requireNonNull(part, "part");
            Objects.requireNonNull(payload, "payload");
        }
    }

    /**
     * Removes a marker from the body or from a part.
     *
     * @param marker the marker identifier
     * @param part the marked part, or empty for a body marker
     */
    record RemoveMarker(ResourceLocation marker, Optional<ResourceLocation> part) implements ProcedureStep {
        /**
         * Validates record invariants.
         */
        public RemoveMarker {
            Objects.requireNonNull(marker, "marker");
            Objects.requireNonNull(part, "part");
        }
    }

    /**
     * Resets a maturation counter of an installed instance.
     *
     * @param instanceId the installed instance
     * @param counter the counter ID
     */
    record ResetMaturation(UUID instanceId, String counter) implements ProcedureStep {
        /**
         * Validates record invariants.
         */
        public ResetMaturation {
            Objects.requireNonNull(instanceId, "instanceId");
            Objects.requireNonNull(counter, "counter");
        }
    }

    /**
     * Harvests a maturation counter's output (for example gene-seed from a living body); the instance stays installed.
     * Fails with {@code maturation_not_ready} before the counter's {@code min_stage}.
     *
     * @param instanceId the installed instance
     * @param counter the counter ID
     */
    record Extract(UUID instanceId, String counter) implements ProcedureStep {
        /**
         * Validates record invariants.
         */
        public Extract {
            Objects.requireNonNull(instanceId, "instanceId");
            Objects.requireNonNull(counter, "counter");
        }
    }

    /**
     * Puts an item at a free address, whatever kind it is: an {@link Install} step for a part, an {@link AddExtension}
     * step for a slot. Use {@link #replace} to swap a part that is still there.
     *
     * @param item the part or implant item
     * @param address the missing part or free slot
     * @return the step, with a fresh Instance ID
     */
    static ProcedureStep attach(ItemStack item, SlotAddress address) {
        return address instanceof SlotAddress.PartTarget target
                ? install(item, target.partId()) : addExtension(item, address);
    }

    /**
     * Takes out whatever is at an address: a {@link Remove} step for a part, a {@link RemoveExtension} step for a slot.
     *
     * @param address the part or occupied slot
     * @return the step
     */
    static ProcedureStep detach(SlotAddress address) {
        return address instanceof SlotAddress.PartTarget target ? remove(target.partId()) : removeExtension(address);
    }

    /**
     * Creates a {@link ResetMaturation} step.
     *
     * @param instanceId the installed instance
     * @param counter the counter ID
     * @return the step
     */
    static ResetMaturation resetMaturation(UUID instanceId, String counter) {
        return new ResetMaturation(instanceId, counter);
    }

    /**
     * Creates an {@link Extract} step.
     *
     * @param instanceId the installed instance
     * @param counter the counter ID
     * @return the step
     */
    static Extract extract(UUID instanceId, String counter) {
        return new Extract(instanceId, counter);
    }

    /**
     * Creates an {@link Install} step with a fresh Instance ID.
     *
     * @param item the part or implant item
     * @param part the missing body part
     * @return the step
     */
    static Install install(ItemStack item, ResourceLocation part) {
        return new Install(item, part, UUID.randomUUID());
    }

    /**
     * Creates a {@link Replace} step with a fresh Instance ID.
     *
     * @param item the part or implant item
     * @param part the body part to replace
     * @return the step
     */
    static Replace replace(ItemStack item, ResourceLocation part) {
        return new Replace(item, part, UUID.randomUUID());
    }

    /**
     * Creates a {@link Remove} step.
     *
     * @param part the body part to remove
     * @return the step
     */
    static Remove remove(ResourceLocation part) {
        return new Remove(part);
    }

    /**
     * Creates an {@link AddExtension} step with a fresh Instance ID.
     *
     * @param item the implant item
     * @param slot the target slot
     * @return the step
     */
    static AddExtension addExtension(ItemStack item, SlotAddress slot) {
        return new AddExtension(item, slot, UUID.randomUUID());
    }

    /**
     * A step of a mod-registered {@link ProcedureStepType}.
     *
     * @param type the step type's registry ID
     * @param params the step's parameters
     * @param inputs items the step may install, taken from the source on completion
     */
    record Custom(ResourceLocation type, JsonObject params, List<ItemStack> inputs) implements ProcedureStep {
        /**
         * Copies the parameters and inputs (one item each).
         */
        public Custom {
            Objects.requireNonNull(type, "type");
            params = Objects.requireNonNull(params, "params").deepCopy();
            inputs = inputs.stream().map(stack -> stack.copyWithCount(1)).toList();
        }

        /**
         * Returns a copy of the parameters.
         *
         * @return the parameters
         */
        @Override
        public JsonObject params() {
            return params.deepCopy();
        }
    }

    /**
     * Creates a {@link Custom} step.
     *
     * @param type the step type's registry ID
     * @param params the step's parameters
     * @param inputs items the step may install
     * @return the step
     */
    static Custom custom(ResourceLocation type, JsonObject params, List<ItemStack> inputs) {
        return new Custom(type, params, inputs);
    }

    /**
     * Creates a {@link RemoveExtension} step addressed by Instance ID.
     *
     * @param instanceId the Instance ID
     * @return the step
     */
    static RemoveExtension removeExtension(UUID instanceId) {
        return new RemoveExtension(Optional.of(instanceId), Optional.empty());
    }

    /**
     * Creates a {@link RemoveExtension} step addressed by slot.
     *
     * @param slot the slot address
     * @return the step
     */
    static RemoveExtension removeExtension(SlotAddress slot) {
        return new RemoveExtension(Optional.empty(), Optional.of(slot));
    }
}
