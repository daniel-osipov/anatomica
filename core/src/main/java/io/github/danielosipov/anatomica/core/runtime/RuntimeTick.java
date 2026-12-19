package io.github.danielosipov.anatomica.core.runtime;

import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.MaturationRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.maturation.MaturationDefinition;
import io.github.danielosipov.anatomica.core.maturation.MaturationMath;
import io.github.danielosipov.anatomica.core.resource.PowerMath;
import io.github.danielosipov.anatomica.core.resource.ResourceEnvironment;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * One pass of lazy runtime bookkeeping for a loaded holder: pools, timed inactive reasons and power upkeep
 * ({@link PowerMath}), and newly reached maturation stages. Returns the same state instance when nothing changed.
 */
public final class RuntimeTick {
    private RuntimeTick() {}

    public record StageReached(UUID instanceId, String counter, int stage) {}

    /**
     * @param power what happened to pools, timed inactive reasons and upkeep; its state lacks the stages
     * @param stages maturation stages reached since the last pass, ascending per counter
     */
    public record Result(BodyState state, PowerMath.Result power, List<StageReached> stages) {
        public Result {
            stages = List.copyOf(stages);
        }
    }

    public static Result run(AnatomicaDataPack pack, UUID ownerId, BodyState state, BodyClock clock,
            ResourceEnvironment environment) {
        PowerMath.Result power = PowerMath.settle(pack, ownerId, state, environment, clock.worldTime());
        List<StageReached> stages = new ArrayList<>();
        return new Result(maturation(pack, power.state(), clock, stages), power, stages);
    }

    private static BodyState maturation(AnatomicaDataPack pack, BodyState state, BodyClock clock, List<StageReached> out) {
        Map<UUID, ImplantInstanceRecord> next = null;
        for (ImplantInstanceRecord inst : state.implants().values()) {
            Optional<ImplantDefinition> def = pack.implant(inst);
            if (def.isEmpty() || def.get().maturation().isEmpty()) {
                continue;
            }
            Map<String, MaturationRecord> records = new LinkedHashMap<>(inst.maturation());
            boolean changed = false;
            for (Map.Entry<String, MaturationDefinition> counter : def.get().maturation().entrySet()) {
                MaturationRecord record = MaturationMath.recordOf(inst, counter.getKey());
                List<Integer> reached = MaturationMath.newlyReached(counter.getValue(), record, clock);
                if (!reached.isEmpty()) {
                    reached.forEach(stage -> out.add(new StageReached(inst.instanceId(), counter.getKey(), stage)));
                    records.put(counter.getKey(), MaturationMath.markReached(record, reached.getLast()));
                    changed = true;
                }
            }
            if (changed) {
                if (next == null) {
                    next = new LinkedHashMap<>(state.implants());
                }
                next.put(inst.instanceId(), inst.withMaturation(records));
            }
        }
        return next == null ? state : state.withImplants(next);
    }
}
