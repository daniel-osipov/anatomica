package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Objects;
import java.util.Optional;

/**
 * An installed implant with a {@code visual} block, as other players see it (Spec 11.3, 15.2): no instance ID,
 * no runtime values.
 *
 * @param variant the variant it is installed as (Spec 5.1)
 * @param hostPartId the body part the implant ultimately sits on (slot chains resolved)
 * @param slotId the slot it occupies; empty for a replacement
 * @param side the side of that slot, or else of the part; an implant in another implant's slot is on the side of that one
 * @param inactive whether the implant currently has an inactive reason (Spec 8.4)
 */
public record VisibleImplantAppearance(
        AnatomicaId implantId,
        Optional<String> variant,
        AnatomicaId hostPartId,
        Optional<String> slotId,
        BodySide side,
        boolean inactive
) {
    public VisibleImplantAppearance {
        Objects.requireNonNull(implantId, "implantId");
        Objects.requireNonNull(variant, "variant");
        Objects.requireNonNull(hostPartId, "hostPartId");
        Objects.requireNonNull(slotId, "slotId");
        Objects.requireNonNull(side, "side");
    }
}
