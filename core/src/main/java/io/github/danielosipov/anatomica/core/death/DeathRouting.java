package io.github.danielosipov.anatomica.core.death;

import java.util.Locale;

/** Where an installed implant goes when its holder dies (Spec 16.1). */
public enum DeathRouting {
    /** Stays in the respawned body. */
    KEEP,
    /** Dropped as an item at the death position. */
    DROP,
    /** Lost. */
    DESTROY,
    /** Moved into the corpse; dropped instead when corpses are disabled. */
    CORPSE;

    public static DeathRouting fromWire(String value) {
        for (DeathRouting routing : values()) {
            if (routing.wireName().equals(value)) {
                return routing;
            }
        }
        throw new IllegalArgumentException("Expected \"keep\", \"drop\", \"destroy\" or \"corpse\"");
    }

    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
