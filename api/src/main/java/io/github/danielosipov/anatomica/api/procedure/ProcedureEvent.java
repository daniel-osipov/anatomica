package io.github.danielosipov.anatomica.api.procedure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Procedure lifecycle events, posted on the NeoForge game event bus on the server.
 */
public abstract class ProcedureEvent extends Event {
    private final Procedure procedure;

    /**
     * Creates the event.
     *
     * @param procedure the procedure
     */
    protected ProcedureEvent(Procedure procedure) {
        this.procedure = Objects.requireNonNull(procedure, "procedure");
    }

    /**
     * Returns the procedure.
     *
     * @return the procedure
     */
    public Procedure procedure() {
        return procedure;
    }

    /**
     * Returns why the procedure runs.
     *
     * @return the cause
     */
    public ProcedureCause cause() {
        return procedure.cause();
    }

    /**
     * Fired after the library's own validation; listeners may add errors or warnings
     * (for example surgical risk).
     */
    public static final class Validate extends ProcedureEvent {
        private final List<ValidationMessage> messages;

        /**
         * Creates the event.
         *
         * @param procedure the procedure
         * @param messages the library's messages so far
         */
        public Validate(Procedure procedure, List<ValidationMessage> messages) {
            super(procedure);
            this.messages = new ArrayList<>(messages);
        }

        /**
         * Returns all messages so far.
         *
         * @return unmodifiable list of messages
         */
        public List<ValidationMessage> messages() {
            return Collections.unmodifiableList(messages);
        }

        /**
         * Adds a blocking error.
         *
         * @param code machine-readable code, namespaced by convention ({@code mymod:too_weak})
         * @param text display text
         */
        public void addError(String code, Component text) {
            messages.add(new ValidationMessage(ValidationMessage.Severity.ERROR, code, ValidationMessage.BODY_WIDE,
                    List.of(), text));
        }

        /**
         * Adds a warning that must be acknowledged.
         *
         * @param code machine-readable code, namespaced by convention ({@code mymod:surgical_risk})
         * @param text display text
         */
        public void addWarning(String code, Component text) {
            messages.add(new ValidationMessage(ValidationMessage.Severity.WARNING, code, ValidationMessage.BODY_WIDE,
                    List.of(), text));
        }
    }

    /**
     * Fired when a validated procedure is about to start. Cancel to reject it.
     */
    public static final class Start extends ProcedureEvent implements ICancellableEvent {
        /**
         * Creates the event.
         *
         * @param procedure the procedure
         */
        public Start(Procedure procedure) {
            super(procedure);
        }
    }

    /**
     * Fired after all steps were applied.
     */
    public static final class Complete extends ProcedureEvent {
        private final List<ItemStack> removed;

        /**
         * Creates the event.
         *
         * @param procedure the procedure
         * @param removed items that left the body and went to the sink
         */
        public Complete(Procedure procedure, List<ItemStack> removed) {
            super(procedure);
            this.removed = List.copyOf(removed);
        }

        /**
         * Returns copies of the items that left the body.
         *
         * @return immutable list of removed items
         */
        public List<ItemStack> removed() {
            return removed.stream().map(ItemStack::copy).toList();
        }
    }

    /**
     * Fired by {@link RunningProcedure#progress(float)}; cancel it to abort the procedure.
     */
    public static final class Progress extends ProcedureEvent implements ICancellableEvent {
        private final float progress;

        /**
         * Creates the event.
         *
         * @param procedure the procedure
         * @param progress progress between 0 and 1
         */
        public Progress(Procedure procedure, float progress) {
            super(procedure);
            this.progress = progress;
        }

        /**
         * Returns the reported progress.
         *
         * @return progress between 0 and 1
         */
        public float progress() {
            return progress;
        }
    }

    /**
     * Fired before a lethal complication hurts the patient; cancel it to prevent the complication.
     */
    public static final class Risk extends ProcedureEvent implements ICancellableEvent {
        /**
         * Creates the event.
         *
         * @param procedure the procedure
         */
        public Risk(Procedure procedure) {
            super(procedure);
        }
    }

    /**
     * Decides what a held Totem does for this procedure; fired during validation (to report it) and when a lethal
     * complication triggers the Totem.
     */
    public static final class Totem extends ProcedureEvent {
        private TotemMode mode;

        /**
         * Creates the event.
         *
         * @param procedure the procedure
         * @param mode the default mode from {@code model/procedure.json}
         */
        public Totem(Procedure procedure, TotemMode mode) {
            super(procedure);
            this.mode = Objects.requireNonNull(mode, "mode");
        }

        /**
         * Returns the mode that applies.
         *
         * @return the Totem mode
         */
        public TotemMode mode() {
            return mode;
        }

        /**
         * Sets the mode that applies.
         *
         * @param mode the Totem mode
         */
        public void setMode(TotemMode mode) {
            this.mode = Objects.requireNonNull(mode, "mode");
        }
    }

    /**
     * Fired when a running procedure ends without changing anatomy.
     */
    public static final class Abort extends ProcedureEvent {
        private final Reason reason;
        private final ValidationResult result;

        /**
         * Why a procedure aborted.
         */
        public enum Reason {
            /** {@link RunningProcedure#abort()} was called. */
            REQUESTED,
            /** Re-validation on {@link RunningProcedure#complete()} failed. */
            REVALIDATION_FAILED,
            /** A {@link Progress} listener cancelled the procedure. */
            CANCELLED,
            /** The patient died. */
            PATIENT_DIED,
            /** The patient logged out. */
            PATIENT_LOGGED_OUT,
            /** The surgeon logged out. */
            SURGEON_LOGGED_OUT,
            /** The server is stopping; running procedures are not persisted. */
            SERVER_STOPPING,
            /** A Totem saved the patient from a complication in {@link TotemMode#SURVIVE_ONLY} mode. */
            TOTEM_SURVIVED
        }

        /**
         * Creates the event.
         *
         * @param procedure the procedure
         * @param reason why it aborted
         * @param result the last validation result
         */
        public Abort(Procedure procedure, Reason reason, ValidationResult result) {
            super(procedure);
            this.reason = Objects.requireNonNull(reason, "reason");
            this.result = Objects.requireNonNull(result, "result");
        }

        /**
         * Returns why the procedure aborted.
         *
         * @return the reason
         */
        public Reason reason() {
            return reason;
        }

        /**
         * Returns the last validation result.
         *
         * @return the validation result
         */
        public ValidationResult result() {
            return result;
        }
    }
}
