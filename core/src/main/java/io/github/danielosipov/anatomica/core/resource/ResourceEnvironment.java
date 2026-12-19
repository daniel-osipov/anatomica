package io.github.danielosipov.anatomica.core.resource;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Map;

/**
 * What resource math needs to know about the holder besides the body.
 *
 * @param freePower whether the holder is in Creative or Spectator, where no pool is consumed (Spec 6.3)
 * @param attributes current value of each attribute that a resource names as {@code max_attribute} (Spec 6)
 * @param adoptAttributes whether settling stores the current values. Not before the holder's first tick: until then
 *        attributes lack equipment modifiers, and adopting them would clamp the pools on every login
 */
public record ResourceEnvironment(boolean freePower, Map<AnatomicaId, Double> attributes, boolean adoptAttributes) {
    /** Nothing free and no attributes. For pure-Java callers that have no entity. */
    public static final ResourceEnvironment NONE = new ResourceEnvironment(false, Map.of(), true);

    public ResourceEnvironment {
        attributes = Map.copyOf(attributes);
    }

    double attribute(AnatomicaId id) {
        return attributes.getOrDefault(id, 0.0);
    }
}
