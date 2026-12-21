package io.github.danielosipov.anatomica.core.death;

import java.util.Objects;
import java.util.function.DoubleSupplier;

/**
 * An implant's {@code on_death} field: routing with and without the {@code keepInventory} game rule, and on a mob
 * (Spec 16.1).
 */
public record OnDeath(Entry keepInventory, Entry noKeepInventory, Entry mob) {
    /** Implants stay with {@code keepInventory} and go to the corpse without it. */
    public static final OnDeath DEFAULT = new OnDeath(DeathRouting.KEEP, DeathRouting.CORPSE);

    /**
     * @param chance how likely an implant that would drop or enter the corpse survives; it is destroyed otherwise
     */
    public record Entry(DeathRouting route, double chance) {
        public Entry {
            Objects.requireNonNull(route, "route");
            if (!(chance >= 0.0 && chance <= 1.0)) {
                throw new IllegalArgumentException("chance must be in [0, 1], was " + chance);
            }
            if (chance < 1.0 && route != DeathRouting.DROP && route != DeathRouting.CORPSE) {
                throw new IllegalArgumentException("chance works only with \"drop\" and \"corpse\"");
            }
        }

        /** The route, or {@link DeathRouting#DESTROY} after a failed roll of {@code random} in {@code [0, 1)}. */
        public DeathRouting roll(DoubleSupplier random) {
            return chance < 1.0 && random.getAsDouble() >= chance ? DeathRouting.DESTROY : route;
        }
    }

    public OnDeath {
        Objects.requireNonNull(keepInventory, "keepInventory");
        Objects.requireNonNull(noKeepInventory, "noKeepInventory");
        Objects.requireNonNull(mob, "mob");
    }

    /** Mobs use {@code noKeepInventory}. */
    public OnDeath(Entry keepInventory, Entry noKeepInventory) {
        this(keepInventory, noKeepInventory, noKeepInventory);
    }

    /** Both routes without a chance; mobs use {@code noKeepInventory}. */
    public OnDeath(DeathRouting keepInventory, DeathRouting noKeepInventory) {
        this(new Entry(keepInventory, 1.0), new Entry(noKeepInventory, 1.0));
    }

    public Entry entry(boolean keepsImplants) {
        return keepsImplants ? keepInventory : noKeepInventory;
    }
}
