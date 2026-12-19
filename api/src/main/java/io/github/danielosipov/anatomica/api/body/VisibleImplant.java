package io.github.danielosipov.anatomica.api.body;

import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * An installed implant whose definition has a {@code visual} block, as every observer may see it.
 *
 * <p>Implants without a {@code visual} block are never visible to other players and never appear here.
 *
 * @param implantId the implant definition ID
 * @param variant the variant it is installed as (Spec 5.1); empty for the base definition
 * @param hostPartId the body part the implant finally sits on, with implant-provided slot chains resolved
 * @param slotId the slot the implant occupies; empty for a replacement
 * @param inactive whether the implant currently has an inactive reason (Spec 8.4); observers see that it is inactive,
 *        never why
 */
public record VisibleImplant(
        ResourceLocation implantId,
        Optional<String> variant,
        ResourceLocation hostPartId,
        Optional<String> slotId,
        boolean inactive
) {
    /**
     * Validates that no component is {@code null}.
     */
    public VisibleImplant {
        Objects.requireNonNull(implantId, "implantId");
        Objects.requireNonNull(variant, "variant");
        Objects.requireNonNull(hostPartId, "hostPartId");
        Objects.requireNonNull(slotId, "slotId");
    }

    /**
     * Returns whether the implant is currently inactive.
     *
     * @return {@link #inactive()}
     * @deprecated renamed to {@link #inactive()}; removed in 1.0
     */
    @Deprecated
    public boolean disabled() {
        return inactive;
    }
}
