package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure-Java representation of a body part or implant origin.
 */
public sealed interface OriginRecord permits OriginRecord.Self, OriginRecord.Player, OriginRecord.Mob {

    Self SELF = new Self();

    record Self() implements OriginRecord {}

    record Player(UUID uuid, Optional<String> name) implements OriginRecord {
        public Player {
            Objects.requireNonNull(uuid, "uuid");
            Objects.requireNonNull(name, "name");
        }
    }

    record Mob(AnatomicaId entityTypeId) implements OriginRecord {
        public Mob {
            Objects.requireNonNull(entityTypeId, "entityTypeId");
        }
    }
}
