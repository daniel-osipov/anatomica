package io.github.danielosipov.anatomica.api.death;

/**
 * Where an installed implant goes when its holder dies (Spec 16.1).
 */
public enum DeathRouting {
    /** It stays installed in the respawned body. */
    KEEP,
    /** It drops as an item at the death position. */
    DROP,
    /** It is lost. */
    DESTROY,
    /** It stays installed in the corpse; {@link #DROP} when corpses are disabled. */
    CORPSE
}
