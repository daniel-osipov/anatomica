package io.github.danielosipov.anatomica.core.maturation;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.time.ClockKind;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A maturation counter declared by an implant (Spec 6.1).
 *
 * @param clock which clock advances the counter
 * @param duration ticks until fully matured
 * @param stages strictly ascending stage thresholds in ticks, each {@code <= duration}; stage {@code n} (1-based)
 *        is reached once elapsed ticks reach {@code stages[n-1]}
 * @param extract optional output harvested by the {@code extract} procedure step
 */
public record MaturationDefinition(ClockKind clock, long duration, List<Long> stages, Optional<Extract> extract) {
    /**
     * What {@code extract} yields.
     *
     * @param output the emitted item or implant
     * @param minStage stage that must be reached first (0 = any)
     * @param reset whether extracting resets the counter
     */
    public record Extract(Output output, int minStage, boolean reset) {
        public Extract {
            Objects.requireNonNull(output, "output");
            if (minStage < 0) {
                throw new IllegalArgumentException("min_stage must be >= 0");
            }
        }
    }

    /** Extracted output: a plain item stack or an implant item. */
    public sealed interface Output {
        record Item(AnatomicaId itemId, int count) implements Output {
            public Item {
                Objects.requireNonNull(itemId, "itemId");
                if (count <= 0) {
                    throw new IllegalArgumentException("count must be > 0");
                }
            }
        }

        record Implant(AnatomicaId implantId) implements Output {
            public Implant {
                Objects.requireNonNull(implantId, "implantId");
            }
        }
    }

    public MaturationDefinition {
        Objects.requireNonNull(clock, "clock");
        Objects.requireNonNull(extract, "extract");
        stages = List.copyOf(stages);
        if (duration <= 0) {
            throw new IllegalArgumentException("duration must be > 0 ticks");
        }
        long previous = 0L;
        for (long stage : stages) {
            if (stage <= previous || stage > duration) {
                throw new IllegalArgumentException("stages must be strictly ascending, > 0 and <= duration");
            }
            previous = stage;
        }
        if (extract.isPresent() && extract.get().minStage() > stages.size()) {
            throw new IllegalArgumentException("extract.min_stage exceeds the number of stages");
        }
    }
}
