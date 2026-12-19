package io.github.danielosipov.anatomica.core.death;

import java.util.Locale;
import java.util.Objects;

/** {@code model/death.json}: which {@code on_death} routing implants take (Spec 16.1). */
public record DeathConfig(KeepImplants keepImplants) {
    public DeathConfig {
        Objects.requireNonNull(keepImplants, "keepImplants");
    }

    /** Affects implant routing only; part states and the natural-body respawn follow the game rule. */
    public enum KeepImplants {
        /** The {@code keepInventory} game rule decides. */
        FOLLOW_KEEP_INVENTORY,
        /** Always the {@code keep_inventory} routings. */
        ALWAYS,
        /** Always the {@code no_keep_inventory} routings. */
        NEVER;

        public static KeepImplants fromWire(String value) {
            for (KeepImplants mode : values()) {
                if (mode.name().toLowerCase(Locale.ROOT).equals(value)) {
                    return mode;
                }
            }
            throw new IllegalArgumentException("Expected \"follow_keep_inventory\", \"always\" or \"never\"");
        }
    }

    /** Whether implants take their {@code keep_inventory} routing under the given game rule. */
    public boolean keepsImplants(boolean keepInventoryRule) {
        return switch (keepImplants) {
            case FOLLOW_KEEP_INVENTORY -> keepInventoryRule;
            case ALWAYS -> true;
            case NEVER -> false;
        };
    }
}
