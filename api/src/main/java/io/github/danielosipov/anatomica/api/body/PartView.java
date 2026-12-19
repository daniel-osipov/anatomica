package io.github.danielosipov.anatomica.api.body;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/**
 * Immutable read-only snapshot of a single body part or organ.
 *
 * @param partId the body part identifier
 * @param state current anatomical state of the part
 * @param origin biological provenance when present (empty if {@code state == PartState.MISSING} or synthetic)
 * @param replacementId the replacement implant ID when {@code state == PartState.REPLACED}
 * @param replacementInstanceId the installed replacement instance UUID when {@code state == PartState.REPLACED}
 * @param markers persistent marker IDs attached directly to this part
 */
public record PartView(
        ResourceLocation partId,
        PartState state,
        Optional<PartOrigin> origin,
        Optional<ResourceLocation> replacementId,
        Optional<UUID> replacementInstanceId,
        Set<ResourceLocation> markers
) {
    /**
     * Validates record invariants and defensively copies marker sets.
     */
    public PartView {
        Objects.requireNonNull(partId, "partId");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(replacementId, "replacementId");
        Objects.requireNonNull(replacementInstanceId, "replacementInstanceId");
        Objects.requireNonNull(markers, "markers");
        markers = Set.copyOf(markers);
    }

    /**
     * Returns whether this part is currently in its {@link PartState#NATURAL} state.
     *
     * @return {@code true} if the part is natural
     */
    public boolean isNatural() {
        return state == PartState.NATURAL;
    }

    /**
     * Returns whether this part is currently {@link PartState#MISSING}.
     *
     * @return {@code true} if the part is missing
     */
    public boolean isMissing() {
        return state == PartState.MISSING;
    }

    /**
     * Returns whether this part is currently {@link PartState#REPLACED}.
     *
     * @return {@code true} if the part is replaced by an implant
     */
    public boolean isReplaced() {
        return state == PartState.REPLACED;
    }

    /**
     * Checks whether the given marker identifier is attached to this part.
     *
     * @param markerId the marker identifier
     * @return {@code true} if the marker is present on this part
     */
    public boolean hasMarker(ResourceLocation markerId) {
        Objects.requireNonNull(markerId, "markerId");
        return markers.contains(markerId);
    }
}
