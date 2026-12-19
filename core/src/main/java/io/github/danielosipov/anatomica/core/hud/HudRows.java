package io.github.danielosipov.anatomica.core.hud;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Which HUD rows a body asks for (Spec 13): abilities and zooms with a hotkey, then implants' {@code hud} blocks. */
public final class HudRows {
    private HudRows() {}

    /** An ability or zoom of one installed instance. */
    public record AbilityRow(UUID instanceId, AnatomicaId abilityId) {}

    /** At most one row per ability, in installation and definition order. */
    public static List<AbilityRow> abilities(AnatomicaDataPack pack, BodyState state, EvaluatedBody evaluated) {
        Set<AbilityRow> rows = new LinkedHashSet<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            ImplantDefinition def = attached(pack, evaluated, inst).orElse(null);
            if (def == null) {
                continue;
            }
            for (AnatomicaId id : def.abilityAndZoomIds()) {
                if (inst.hotkeys().containsKey(id)) {
                    rows.add(new AbilityRow(inst.instanceId(), id));
                }
            }
        }
        for (ImplantInstanceRecord inst : state.implants().values()) {
            attached(pack, evaluated, inst).ifPresent(def -> def.hud().values().forEach(item -> {
                if (item instanceof HudItem.Ability ability) {
                    rows.add(new AbilityRow(inst.instanceId(), ability.ability()));
                }
            }));
        }
        return new ArrayList<>(rows);
    }

    /** Resources that {@code hud} blocks show whatever their {@link ResourceHud} says. */
    public static Set<AnatomicaId> requestedResources(AnatomicaDataPack pack, BodyState state, EvaluatedBody evaluated) {
        Set<AnatomicaId> out = new LinkedHashSet<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            attached(pack, evaluated, inst).ifPresent(def -> def.hud().values().forEach(item -> {
                if (item instanceof HudItem.Resource resource) {
                    out.add(resource.resource());
                }
            }));
        }
        return out;
    }

    private static Optional<ImplantDefinition> attached(AnatomicaDataPack pack, EvaluatedBody evaluated,
            ImplantInstanceRecord inst) {
        return evaluated.activeInstanceIds().contains(inst.instanceId()) ? pack.implant(inst) : Optional.empty();
    }
}
