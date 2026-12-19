package io.github.danielosipov.anatomica.core.ability;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.effect.EffectAction;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * An active ability declared by an {@code anatomica:active_ability} block (Spec 8.1, 8.3). Its ID is the implant's
 * namespace plus the block key. A {@linkplain #toggle() toggle} switches on and off instead of running once.
 *
 * @param costs pool resources spent per activation (for a toggle: per switch-on)
 */
public record AbilityDefinition(
        AnatomicaId id,
        AbilityInput input,
        long cooldownTicks,
        Map<AnatomicaId, Double> costs,
        Map<String, EffectAction> actions,
        Optional<Toggle> toggle
) {
    /**
     * A toggle ability's settings (Spec 8.3).
     *
     * @param initiallyOn the state of a freshly installed instance
     * @param controls effect keys of the same implant that are inactive ({@code toggled_off}) while off
     * @param drainPerTick pool drain per tick while on
     */
    public record Toggle(boolean initiallyOn, Set<String> controls, Map<AnatomicaId, Double> drainPerTick) {
        public Toggle {
            controls = Collections.unmodifiableSet(new LinkedHashSet<>(controls));
            drainPerTick = Collections.unmodifiableMap(new LinkedHashMap<>(drainPerTick));
        }
    }

    public AbilityDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(input, "input");
        if (cooldownTicks < 0) {
            throw new IllegalArgumentException("cooldown must be >= 0 ticks");
        }
        costs = Collections.unmodifiableMap(new LinkedHashMap<>(costs));
        actions = Collections.unmodifiableMap(new LinkedHashMap<>(actions));
        Objects.requireNonNull(toggle, "toggle");
    }

    /** A one-shot ability. */
    public AbilityDefinition(AnatomicaId id, AbilityInput input, long cooldownTicks, Map<AnatomicaId, Double> costs,
            Map<String, EffectAction> actions) {
        this(id, input, cooldownTicks, costs, actions, Optional.empty());
    }

    public boolean isToggle() {
        return toggle.isPresent();
    }
}
