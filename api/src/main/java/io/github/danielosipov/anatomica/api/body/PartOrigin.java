package io.github.danielosipov.anatomica.api.body;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/**
 * Provenance of a natural body part or biological implant.
 */
public sealed interface PartOrigin permits PartOrigin.Self, PartOrigin.PlayerOrigin, PartOrigin.MobOrigin {

    /** Singleton origin representing the body owner's own native tissue. */
    Self SELF = new Self();

    /**
     * Checks whether this origin belongs to the given body owner UUID.
     *
     * @param ownerId the UUID of the owning entity
     * @return {@code true} if the part is native to {@code ownerId}
     */
    boolean isSelfFor(UUID ownerId);

    /**
     * Origin indicating the body owner's own original part.
     */
    record Self() implements PartOrigin {
        @Override
        public boolean isSelfFor(UUID ownerId) {
            Objects.requireNonNull(ownerId, "ownerId");
            return true;
        }
    }

    /**
     * Origin indicating tissue harvested from a specific player.
     *
     * @param playerId UUID of the source player
     * @param playerName optional cached player name for display/skin lookup
     */
    record PlayerOrigin(UUID playerId, Optional<String> playerName) implements PartOrigin {
        /**
         * Validates record invariants.
         */
        public PlayerOrigin {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(playerName, "playerName");
        }

        @Override
        public boolean isSelfFor(UUID ownerId) {
            Objects.requireNonNull(ownerId, "ownerId");
            return playerId.equals(ownerId);
        }
    }

    /**
     * Origin indicating tissue harvested from a non-player mob entity type.
     *
     * @param entityTypeId registry identifier of the source mob entity type
     */
    record MobOrigin(ResourceLocation entityTypeId) implements PartOrigin {
        /**
         * Validates record invariants.
         */
        public MobOrigin {
            Objects.requireNonNull(entityTypeId, "entityTypeId");
        }

        @Override
        public boolean isSelfFor(UUID ownerId) {
            Objects.requireNonNull(ownerId, "ownerId");
            return false;
        }
    }
}
