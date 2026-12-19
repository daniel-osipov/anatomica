package io.github.danielosipov.anatomica.api.condition;

import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * What a condition is evaluated against.
 *
 * <p>{@code body} never contains the implant being checked, so a condition describes the body it is installed
 * into; this keeps "only one per body" conditions valid after installation.
 *
 * @param body the (possibly simulated) body, without the implant being checked
 * @param implantId the implant being checked
 * @param implantOrigin the origin carried by the implant being checked, if any
 * @param worldTime the holder's current {@code world_time}
 * @param playTime the holder's current {@code play_time}
 */
public record ConditionContext(BodyView body, ResourceLocation implantId, Optional<PartOrigin> implantOrigin,
        long worldTime, long playTime) {
    /**
     * Validates record invariants.
     */
    public ConditionContext {
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(implantId, "implantId");
        Objects.requireNonNull(implantOrigin, "implantOrigin");
    }
}
