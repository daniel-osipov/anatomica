package io.github.danielosipov.anatomica.core.condition;

import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Inputs for evaluating a {@link Condition}.
 *
 * <p>The subject implant instance (if any) is never part of {@code body} or {@code installed}: conditions
 * describe the body the subject is installed into, so {@code not has_implant(self)} stays valid after install.
 *
 * @param body evaluated body excluding the subject instance
 * @param installed known installed implant instances excluding the subject instance
 * @param tagsOf tag lookup for installed instances, variant included (empty for unknown implants)
 * @param subjectImplant the implant whose condition is evaluated, resolving {@code "self"}
 * @param subjectOrigin the origin carried by the subject implant or part item
 * @param time the clocks and last procedure timestamps, for cooldown conditions
 */
public record ConditionContext(
        EvaluatedBody body,
        List<ImplantInstanceRecord> installed,
        Function<ImplantInstanceRecord, Set<AnatomicaId>> tagsOf,
        Optional<AnatomicaId> subjectImplant,
        Optional<OriginRecord> subjectOrigin,
        Time time
) {
    /**
     * Clocks for time-based conditions (Spec 6.1).
     *
     * @param lastProcedureWorldTime {@code world_time} of the body's last procedure (0 if never)
     * @param lastProcedurePlayTime {@code play_time} of the body's last procedure (0 if never)
     */
    public record Time(BodyClock clock, long lastProcedureWorldTime, long lastProcedurePlayTime) {
        /** Both clocks at 0 and no procedure yet. */
        public static final Time ZERO = new Time(new BodyClock() {
            @Override
            public long worldTime() {
                return 0L;
            }

            @Override
            public long playTime() {
                return 0L;
            }
        }, 0L, 0L);

        public Time {
            Objects.requireNonNull(clock, "clock");
        }

        public boolean hadProcedure() {
            return lastProcedureWorldTime != 0L || lastProcedurePlayTime != 0L;
        }
    }

    /** A context without clocks ({@link Time#ZERO}). */
    public ConditionContext(EvaluatedBody body, List<ImplantInstanceRecord> installed,
            Function<ImplantInstanceRecord, Set<AnatomicaId>> tagsOf, Optional<AnatomicaId> subjectImplant,
            Optional<OriginRecord> subjectOrigin) {
        this(body, installed, tagsOf, subjectImplant, subjectOrigin, Time.ZERO);
    }

    public ConditionContext {
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(tagsOf, "tagsOf");
        Objects.requireNonNull(subjectImplant, "subjectImplant");
        Objects.requireNonNull(subjectOrigin, "subjectOrigin");
        Objects.requireNonNull(time, "time");
        installed = List.copyOf(Objects.requireNonNull(installed, "installed"));
    }
}
