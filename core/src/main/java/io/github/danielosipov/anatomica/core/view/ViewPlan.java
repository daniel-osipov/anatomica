package io.github.danielosipov.anatomica.core.view;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.data.ViewConfig;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.effect.EffectPlan;
import io.github.danielosipov.anatomica.core.effect.EffectSet;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What a body changes about its owner's view right now: {@code anatomica:fov} and {@code anatomica:zoom} blocks of
 * effective implants that no toggle switched off (Spec 8.1). A client computes it from its synced body and pack.
 *
 * @param fov product of the FOV multipliers, within the limits of {@code model/view.json}
 * @param zooms usable zooms by instance and zoom ID
 */
public record ViewPlan(double fov, Map<UUID, Map<AnatomicaId, EffectBlock.Zoom>> zooms) {
    public static final ViewPlan NONE = new ViewPlan(1.0, Map.of());

    public ViewPlan {
        zooms = Collections.unmodifiableMap(new LinkedHashMap<>(zooms));
    }

    public static ViewPlan of(AnatomicaDataPack pack, BodyState state, EvaluatedBody evaluated) {
        double fov = 1.0;
        Map<UUID, Map<AnatomicaId, EffectBlock.Zoom>> zooms = new LinkedHashMap<>();
        Set<EffectPlan.CopyGroup> scaledSeen = new HashSet<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            Optional<ImplantDefinition> def = pack.implant(inst);
            if (def.isEmpty() || !evaluated.isEffective(inst.instanceId())) {
                continue;
            }
            Set<String> off = Toggles.offKeys(def.get(), inst);
            Map<AnatomicaId, EffectBlock.Zoom> usable = new LinkedHashMap<>(def.get().zooms());
            usable.keySet().removeIf(id -> off.contains(Toggles.key(id)));
            if (!usable.isEmpty()) {
                zooms.put(inst.instanceId(), Collections.unmodifiableMap(usable));
            }
            EffectSet set = def.get().effectSet();
            if (set.stacking() == EffectSet.Stacking.EACH
                    || scaledSeen.add(EffectPlan.CopyGroup.of(set.stacking(), inst))) {
                for (Map.Entry<String, EffectBlock.Fov> block : set.fovs().entrySet()) {
                    fov *= off.contains(block.getKey()) ? 1.0 : block.getValue().multiplier();
                }
            }
        }
        ViewConfig limits = pack.model(ModelSections.VIEW);
        return new ViewPlan(Math.max(limits.fovMin(), Math.min(limits.fovMax(), fov)), zooms);
    }

    /** The zoom {@code zoomId} of {@code instanceId}, if it can be used now. */
    public Optional<EffectBlock.Zoom> zoom(UUID instanceId, AnatomicaId zoomId) {
        return Optional.ofNullable(zooms.getOrDefault(instanceId, Map.of()).get(zoomId));
    }
}
