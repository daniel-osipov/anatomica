package io.github.danielosipov.anatomica.api.client;

/**
 * Custom rendering on one body part's model bone, for living players and corpses, in third and first person.
 *
 * <p>Register layers through {@link RegisterBodyPartLayersEvent}. A layer runs after Anatomica drew the limb and the
 * implant's JSON cuboids, with the pose stack already moved into the bone's space (the space JSON cuboids use).
 */
@FunctionalInterface
public interface BodyPartRenderLayer {
    /**
     * Renders this layer for one bone in one frame.
     *
     * @param context what is being rendered and where; valid only during this call
     */
    void render(BodyPartRenderContext context);
}
