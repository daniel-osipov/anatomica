package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.effect.EffectBlock.Conceal;
import io.github.danielosipov.anatomica.core.effect.EffectBlock.ShowAs;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The appearance other players receive while {@code anatomica:conceal} blocks are active (Spec 11.6). The server sends
 * only the result, so a modified client has nothing to reveal.
 */
public final class Concealment {
    private static final VisiblePartAppearance HIDDEN = new VisiblePartAppearance(CorePartState.MISSING,
            OriginRecord.SELF, Optional.empty(), Optional.empty());

    private Concealment() {}

    /**
     * Applies every block to {@code full}. A limb replaced by a matching implant is concealed like a named part, and
     * {@code hidden} wins over {@code natural}. {@link BodyAppearance#legless} stays true to the body.
     *
     * @param pack resolves the implants' tags
     * @return {@code full} itself if there is nothing to conceal
     */
    public static BodyAppearance apply(BodyAppearance full, List<Conceal> conceals, AnatomicaDataPack pack) {
        if (conceals.isEmpty()) {
            return full;
        }
        Map<AnatomicaId, ShowAs> shown = new HashMap<>();
        for (Conceal conceal : conceals) {
            conceal.parts().forEach(id -> show(shown, id, conceal.showAs()));
            full.visibleParts().forEach((id, part) -> {
                if (part.replacementId().isPresent()
                        && matches(conceal, part.replacementId().get(), part.replacementVariant(), pack)) {
                    show(shown, id, conceal.showAs());
                }
            });
        }

        Map<AnatomicaId, VisiblePartAppearance> parts = new LinkedHashMap<>(full.visibleParts());
        parts.replaceAll((id, part) -> {
            ShowAs as = shown.get(id);
            return as == null ? part : as == ShowAs.HIDDEN ? HIDDEN : VisiblePartAppearance.NATURAL;
        });

        List<VisibleImplantAppearance> implants = new ArrayList<>();
        for (VisibleImplantAppearance implant : full.visibleImplants()) {
            ShowAs host = shown.get(implant.hostPartId());
            boolean gone = host == ShowAs.HIDDEN || host == ShowAs.NATURAL && implant.slotId().isEmpty()
                    || conceals.stream().anyMatch(c -> matches(c, implant.implantId(), implant.variant(), pack));
            if (!gone) {
                implants.add(implant);
            }
        }

        boolean standsOnALeg = shown.get(CoreIds.LEFT_LEG) == ShowAs.NATURAL
                || shown.get(CoreIds.RIGHT_LEG) == ShowAs.NATURAL;
        return new BodyAppearance(parts, full.legless(), implants,
                full.skinless() && !shown.containsKey(CoreIds.SKIN), full.lowered() && !standsOnALeg);
    }

    private static void show(Map<AnatomicaId, ShowAs> shown, AnatomicaId part, ShowAs as) {
        shown.merge(part, as, (a, b) -> a == ShowAs.HIDDEN ? a : b);
    }

    private static boolean matches(Conceal conceal, AnatomicaId implant, Optional<String> variant,
            AnatomicaDataPack pack) {
        if (conceal.implants().isEmpty()) {
            return false;
        }
        Set<AnatomicaId> tags = pack.implant(implant, variant).map(ImplantDefinition::tags).orElse(Set.of());
        for (String entry : conceal.implants()) {
            if (entry.startsWith("#")
                    ? tags.contains(AnatomicaId.parse(entry.substring(1)))
                    : entry.equals(implant.toString())) {
                return true;
            }
        }
        return false;
    }
}
