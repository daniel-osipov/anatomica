package io.github.danielosipov.anatomica.core.ability;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Server-stored hotkeys (Spec 8.3, 15.1). They live on the implant instance, so they travel with its item. An ability
 * has at most one hotkey; one hotkey may belong to several abilities.
 */
public final class Hotkeys {
    private Hotkeys() {}

    public enum Result { OK, UNKNOWN_INSTANCE, UNKNOWN_ABILITY, NOT_KEYBIND }

    /** {@code state} is the unchanged body unless the result is {@link Result#OK}. */
    public record Outcome(BodyState state, Result result) {}

    /** Assigns {@code hotkey} to a keybind ability or zoom of an installed instance, or clears it if empty. */
    public static Outcome assign(AnatomicaDataPack pack, BodyState state, UUID instanceId, AnatomicaId abilityId,
            Optional<Hotkey> hotkey) {
        ImplantInstanceRecord inst = state.implants().get(instanceId);
        if (inst == null) {
            return new Outcome(state, Result.UNKNOWN_INSTANCE);
        }
        Result allowed = hotkey.isEmpty() ? Result.OK : assignable(pack, inst, abilityId);
        if (allowed != Result.OK || hotkey.equals(Optional.ofNullable(inst.hotkeys().get(abilityId)))) {
            return new Outcome(state, allowed);
        }
        Map<AnatomicaId, Hotkey> next = new LinkedHashMap<>(inst.hotkeys());
        hotkey.ifPresentOrElse(key -> next.put(abilityId, key), () -> next.remove(abilityId));
        return new Outcome(state.withImplant(inst.withHotkeys(next)), Result.OK);
    }

    private static Result assignable(AnatomicaDataPack pack, ImplantInstanceRecord inst, AnatomicaId id) {
        Optional<ImplantDefinition> def = pack.implant(inst);
        AbilityDefinition ability = def.map(d -> d.abilities().get(id)).orElse(null);
        if (ability == null) {
            return def.isPresent() && def.get().zooms().containsKey(id) ? Result.OK : Result.UNKNOWN_ABILITY;
        }
        return ability.input() == AbilityInput.KEYBIND ? Result.OK : Result.NOT_KEYBIND;
    }
}
