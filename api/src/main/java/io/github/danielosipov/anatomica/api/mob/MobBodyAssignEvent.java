package io.github.danielosipov.anatomica.api.mob;

import java.util.Objects;
import java.util.Optional;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired on the game event bus, server-side, before a mob gets a body (Spec 4.1): from a spawn loadout, the API or a
 * command. Not fired if the loadout rolled nothing, nor when a mob converts and keeps its body.
 *
 * <p>Change the loadout with {@link #setLoadout}. If canceled, the mob stays as it is.
 *
 * <p>For spawn loadouts this fires on the mob's first tick, so the mob is in the world already.
 */
public final class MobBodyAssignEvent extends Event implements ICancellableEvent {
    private final Mob mob;
    private final Optional<MobSpawnType> spawnType;
    private MobLoadout loadout;

    /**
     * Creates the event.
     *
     * @param mob the mob
     * @param spawnType how the mob spawned, or empty if the API or a command assigns the body
     * @param loadout the loadout
     */
    public MobBodyAssignEvent(Mob mob, Optional<MobSpawnType> spawnType, MobLoadout loadout) {
        this.mob = Objects.requireNonNull(mob, "mob");
        this.spawnType = Objects.requireNonNull(spawnType, "spawnType");
        this.loadout = Objects.requireNonNull(loadout, "loadout");
    }

    /**
     * Returns the mob.
     *
     * @return the mob
     */
    public Mob mob() {
        return mob;
    }

    /**
     * Returns how the mob spawned.
     *
     * @return the spawn type, or empty if the API or a command assigns the body
     */
    public Optional<MobSpawnType> spawnType() {
        return spawnType;
    }

    /**
     * Returns the loadout that will apply.
     *
     * @return the loadout
     */
    public MobLoadout loadout() {
        return loadout;
    }

    /**
     * Changes the loadout.
     *
     * @param loadout the new loadout
     */
    public void setLoadout(MobLoadout loadout) {
        this.loadout = Objects.requireNonNull(loadout, "loadout");
    }
}
