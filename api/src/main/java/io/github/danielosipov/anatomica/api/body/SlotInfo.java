package io.github.danielosipov.anatomica.api.body;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/**
 * A slot that currently exists on a body.
 *
 * @param address the slot address
 * @param category the slot category, or empty for an uncategorized slot that accepts any extension
 * @param occupant the Instance ID occupying the slot, if any (including implants from removed mods)
 */
public record SlotInfo(SlotAddress address, Optional<ResourceLocation> category, Optional<UUID> occupant) {
    /**
     * Validates record invariants.
     */
    public SlotInfo {
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(occupant, "occupant");
    }

    /**
     * Returns whether no implant occupies this slot.
     *
     * @return {@code true} if the slot is free
     */
    public boolean isFree() {
        return occupant.isEmpty();
    }
}
