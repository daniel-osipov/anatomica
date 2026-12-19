package io.github.danielosipov.anatomica.core.decay;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.body.PartKind;
import java.util.Map;
import java.util.Objects;

/**
 * Decay tuning from {@code model/decay.json} (Spec 12.1).
 *
 * @param defaultTicks freshness of a removed part when neither its ID nor its kind has an override
 * @param kindTicks freshness per part kind
 * @param partTicks freshness per part ID (highest priority)
 * @param biologicalImplantTicks freshness of implant items tagged {@code anatomica:biological}
 * @param decayResult item a spoiled stack converts into
 * @param sweepIntervalTicks ticks between player inventory sweeps
 * @param coolingPresets named decay rates for cooling devices (e.g. {@code cryo = 0.0})
 */
public record DecayConfig(
        long defaultTicks,
        Map<PartKind, Long> kindTicks,
        Map<AnatomicaId, Long> partTicks,
        long biologicalImplantTicks,
        AnatomicaId decayResult,
        int sweepIntervalTicks,
        Map<String, Double> coolingPresets
) {
    public DecayConfig {
        Objects.requireNonNull(decayResult, "decayResult");
        kindTicks = Map.copyOf(kindTicks);
        partTicks = Map.copyOf(partTicks);
        coolingPresets = Map.copyOf(coolingPresets);
    }

    /** Freshness of a freshly removed natural part. */
    public long ticksFor(PartDefinition part) {
        Long byId = partTicks.get(part.id());
        if (byId != null) {
            return byId;
        }
        return kindTicks.getOrDefault(part.kind(), defaultTicks);
    }
}
