package io.github.danielosipov.anatomica.core.ability;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Toggle ability state (Spec 8.3): an instance stores a toggle's state only once it was switched; until then the
 * definition's {@code initially} applies.
 */
public final class Toggles {
    private Toggles() {}

    /** Whether {@code toggle} (an ability of {@code inst}'s implant) is on; a one-shot ability counts as on. */
    public static boolean isOn(ImplantInstanceRecord inst, AbilityDefinition toggle) {
        return toggle.toggle().map(t -> inst.toggles().getOrDefault(toggle.id(), t.initiallyOn())).orElse(true);
    }

    /** Effect keys of {@code def} that are inactive with reason {@code toggled_off} on {@code inst}. */
    public static Set<String> offKeys(ImplantDefinition def, ImplantInstanceRecord inst) {
        Set<String> out = new LinkedHashSet<>();
        for (AbilityDefinition ability : def.abilities().values()) {
            if (ability.isToggle() && !isOn(inst, ability)) {
                out.addAll(ability.toggle().get().controls());
            }
        }
        return out;
    }

    /** Whether the block at {@code key} of {@code def} is switched off on {@code inst}. */
    public static boolean isOff(ImplantDefinition def, ImplantInstanceRecord inst, String key) {
        return offKeys(def, inst).contains(key);
    }

    /** A toggle that was switched. */
    public record Switched(UUID instanceId, AnatomicaId abilityId) {}

    /** A body after switching toggles off, and which ones. */
    public record SwitchOff(BodyState state, List<Switched> switched) {
        public SwitchOff {
            switched = List.copyOf(switched);
        }
    }

    /** Stores {@code on} for the toggle {@code abilityId} of an installed instance. */
    public static BodyState set(BodyState state, UUID instanceId, AnatomicaId abilityId, boolean on) {
        ImplantInstanceRecord inst = state.implants().get(instanceId);
        if (inst == null) {
            throw new IllegalArgumentException("Implant instance '" + instanceId + "' is not installed");
        }
        Map<AnatomicaId, Boolean> next = new LinkedHashMap<>(inst.toggles());
        next.put(abilityId, on);
        return state.withImplant(inst.withToggles(next));
    }

    /**
     * Switches off every toggle that is on and drains {@code resource}: a depleted pool cannot keep them running
     * (Spec 8.3).
     */
    public static SwitchOff switchOffDraining(AnatomicaDataPack pack, BodyState state, AnatomicaId resource) {
        BodyState next = state;
        List<Switched> switched = new ArrayList<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            Optional<ImplantDefinition> def = pack.implant(inst);
            if (def.isEmpty()) {
                continue;
            }
            for (AbilityDefinition ability : def.get().abilities().values()) {
                if (ability.isToggle() && ability.toggle().get().drainPerTick().containsKey(resource)
                        && isOn(inst, ability)) {
                    next = set(next, inst.instanceId(), ability.id(), false);
                    switched.add(new Switched(inst.instanceId(), ability.id()));
                }
            }
        }
        return new SwitchOff(next, switched);
    }

    /** {@code ability}'s effect key: the ability ID's path. */
    public static String key(AnatomicaId abilityId) {
        return abilityId.path();
    }
}
