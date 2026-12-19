package io.github.danielosipov.anatomica.api.procedure;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/**
 * An immutable description of a procedure: patient, optional surgeon and location, item source and sink,
 * and ordered steps.
 *
 * {@snippet :
 * Procedure op = Procedure.builder(patient)
 *         .surgeon(surgeon)
 *         .source(AnatomicaApi.procedures().inventorySource(surgeon))
 *         .sink(AnatomicaApi.procedures().inventorySink(surgeon))
 *         .step(ProcedureStep.replace(armStack, BodyParts.RIGHT_ARM))
 *         .build();
 * ValidationResult check = AnatomicaApi.procedures().validate(op);
 * if (check.isValid()) {
 *     AnatomicaApi.procedures().start(op, check.warnings()).complete();
 * }
 * }
 *
 * @param patient the body holder being operated on: a player or a corpse
 * @param surgeon the entity performing the procedure, if any
 * @param location the machine or bed position, if any
 * @param source where step input items come from
 * @param sink where removed items go
 * @param steps the ordered steps
 * @param cause why the procedure runs; carried in every {@link ProcedureEvent}
 */
public record Procedure(
        Entity patient,
        Optional<Entity> surgeon,
        Optional<BlockPos> location,
        ProcedureItemSource source,
        ProcedureItemSink sink,
        List<ProcedureStep> steps,
        ProcedureCause cause
) {
    /**
     * Validates record invariants and copies the step list.
     */
    public Procedure {
        Objects.requireNonNull(patient, "patient");
        Objects.requireNonNull(surgeon, "surgeon");
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(sink, "sink");
        steps = List.copyOf(Objects.requireNonNull(steps, "steps"));
        Objects.requireNonNull(cause, "cause");
    }

    /**
     * Starts building a procedure for {@code patient}.
     *
     * @param patient the body holder being operated on
     * @return a new builder
     */
    public static Builder builder(Entity patient) {
        return new Builder(patient);
    }

    /**
     * Fluent builder for {@link Procedure}.
     */
    public static final class Builder {
        private final Entity patient;
        private Entity surgeon;
        private BlockPos location;
        private ProcedureItemSource source;
        private ProcedureItemSink sink;
        private final List<ProcedureStep> steps = new ArrayList<>();
        private ProcedureCause cause = ProcedureCause.SURGERY;

        private Builder(Entity patient) {
            this.patient = Objects.requireNonNull(patient, "patient");
        }

        /**
         * Sets the surgeon.
         *
         * @param surgeon the entity performing the procedure
         * @return this builder
         */
        public Builder surgeon(Entity surgeon) {
            this.surgeon = Objects.requireNonNull(surgeon, "surgeon");
            return this;
        }

        /**
         * Sets the location.
         *
         * @param location the machine or bed position
         * @return this builder
         */
        public Builder at(BlockPos location) {
            this.location = Objects.requireNonNull(location, "location").immutable();
            return this;
        }

        /**
         * Sets the item source.
         *
         * @param source where step input items come from
         * @return this builder
         */
        public Builder source(ProcedureItemSource source) {
            this.source = Objects.requireNonNull(source, "source");
            return this;
        }

        /**
         * Sets the item sink.
         *
         * @param sink where removed items go
         * @return this builder
         */
        public Builder sink(ProcedureItemSink sink) {
            this.sink = Objects.requireNonNull(sink, "sink");
            return this;
        }

        /**
         * Appends a step.
         *
         * @param step the step
         * @return this builder
         */
        public Builder step(ProcedureStep step) {
            steps.add(Objects.requireNonNull(step, "step"));
            return this;
        }

        /**
         * Appends steps.
         *
         * @param steps the steps, in order
         * @return this builder
         */
        public Builder steps(List<ProcedureStep> steps) {
            steps.forEach(this::step);
            return this;
        }

        /**
         * Sets why the procedure runs; {@link ProcedureCause#SURGERY} by default.
         *
         * @param cause the cause
         * @return this builder
         */
        public Builder cause(ProcedureCause cause) {
            this.cause = Objects.requireNonNull(cause, "cause");
            return this;
        }

        /**
         * Builds the procedure.
         *
         * @return the immutable procedure
         * @throws IllegalStateException if no source or sink was set
         */
        public Procedure build() {
            if (source == null || sink == null) {
                throw new IllegalStateException("A procedure needs an item source and an item sink");
            }
            return new Procedure(patient, Optional.ofNullable(surgeon), Optional.ofNullable(location), source, sink, steps,
                    cause);
        }
    }
}
