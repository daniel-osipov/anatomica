package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.implant.StoredItem;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Persisted Storage Format v1 entry for an installed implant instance.
 *
 * @param inactiveReasons why the instance is inactive (Spec 8.4), each with the {@code world_time} at which it ends or
 *        {@code 0} while it lasts until removed; {@link CoreIds#DISABLED_REASON} is a temporary disable
 * @param charge reserved, unused
 * @param maturation maturation counter progress keyed by counter ID
 * @param abilityCooldowns {@code world_time} at which each active ability is ready again (optional field)
 * @param storedItem the whole source item, returned on removal (Spec 15.1); empty for instances from before it was
 *        kept or created without an item
 * @param toggles the on/off state of toggle abilities switched away from their {@code initially} state (Spec 8.3)
 * @param hotkeys the hotkey of each ability that has one (Spec 8.3)
 * @param variant the item variant it was installed as (Spec 5.1); kept even if the definition no longer has it
 */
public record ImplantInstanceRecord(
        UUID instanceId,
        AnatomicaId implantId,
        ImplantKind kind,
        String slotAddress,
        Optional<OriginRecord> origin,
        long installedWorldTime,
        long installedPlayTime,
        Map<AnatomicaId, Long> inactiveReasons,
        double charge,
        Map<String, MaturationRecord> maturation,
        Map<AnatomicaId, Long> abilityCooldowns,
        Optional<StoredItem> storedItem,
        Map<AnatomicaId, Boolean> toggles,
        Map<AnatomicaId, Hotkey> hotkeys,
        Optional<String> variant
) {
    public ImplantInstanceRecord {
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(implantId, "implantId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(slotAddress, "slotAddress");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(inactiveReasons, "inactiveReasons");
        Objects.requireNonNull(maturation, "maturation");
        Objects.requireNonNull(abilityCooldowns, "abilityCooldowns");
        inactiveReasons.values().forEach(until -> {
            if (until < 0L) {
                throw new IllegalArgumentException("Inactive reason end must be >= 0, was " + until);
            }
        });
        inactiveReasons = Collections.unmodifiableMap(new LinkedHashMap<>(inactiveReasons));
        maturation = Collections.unmodifiableMap(new LinkedHashMap<>(maturation));
        abilityCooldowns = Collections.unmodifiableMap(new LinkedHashMap<>(abilityCooldowns));
        Objects.requireNonNull(storedItem, "storedItem");
        toggles = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(toggles, "toggles")));
        hotkeys = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(hotkeys, "hotkeys")));
        Objects.requireNonNull(variant, "variant");
    }

    /**
     * A plain installed instance: no reasons other than a temporary disable, no cooldowns, stored item, toggles or
     * hotkeys.
     */
    public ImplantInstanceRecord(
            UUID instanceId,
            AnatomicaId implantId,
            ImplantKind kind,
            String slotAddress,
            Optional<OriginRecord> origin,
            long installedWorldTime,
            long installedPlayTime,
            long disabledUntilWorldTime,
            double charge,
            Map<String, MaturationRecord> maturation
    ) {
        this(instanceId, implantId, kind, slotAddress, origin, installedWorldTime, installedPlayTime,
                disabledReasons(disabledUntilWorldTime), charge, maturation, Map.of(), Optional.empty(), Map.of(),
                Map.of(), Optional.empty());
    }

    private static Map<AnatomicaId, Long> disabledReasons(long disabledUntilWorldTime) {
        return disabledUntilWorldTime > 0L ? Map.of(CoreIds.DISABLED_REASON, disabledUntilWorldTime) : Map.of();
    }

    /** Whether at least one inactive reason applies, so the instance provides nothing (Spec 8.4). */
    public boolean inactive() {
        return !inactiveReasons.isEmpty();
    }

    /** Whether a temporary disable is currently stored (expiry is applied by the runtime ticker). */
    public boolean disabled() {
        return inactiveReasons.containsKey(CoreIds.DISABLED_REASON);
    }

    /** {@code world_time} at which the temporary disable ends; {@code 0} when not disabled. */
    public long disabledUntilWorldTime() {
        return inactiveReasons.getOrDefault(CoreIds.DISABLED_REASON, 0L);
    }

    public ImplantInstanceRecord withInstanceId(UUID newInstanceId) {
        return toBuilder(newInstanceId).build();
    }

    /** Sets ({@code > 0}) or clears ({@code 0}) the temporary disable, keeping other reasons. */
    public ImplantInstanceRecord withDisabledUntilWorldTime(long newDisabledUntilWorldTime) {
        Map<AnatomicaId, Long> next = new LinkedHashMap<>(inactiveReasons);
        if (newDisabledUntilWorldTime > 0L) {
            next.put(CoreIds.DISABLED_REASON, newDisabledUntilWorldTime);
        } else {
            next.remove(CoreIds.DISABLED_REASON);
        }
        return withInactiveReasons(next);
    }

    public ImplantInstanceRecord withInactiveReasons(Map<AnatomicaId, Long> newInactiveReasons) {
        return toBuilder().inactiveReasons(newInactiveReasons).build();
    }

    public ImplantInstanceRecord withMaturation(Map<String, MaturationRecord> newMaturation) {
        return toBuilder().maturation(newMaturation).build();
    }

    public ImplantInstanceRecord withAbilityCooldowns(Map<AnatomicaId, Long> newAbilityCooldowns) {
        return toBuilder().abilityCooldowns(newAbilityCooldowns).build();
    }

    public ImplantInstanceRecord withStoredItem(Optional<StoredItem> newStoredItem) {
        return toBuilder().storedItem(newStoredItem).build();
    }

    public ImplantInstanceRecord withToggles(Map<AnatomicaId, Boolean> newToggles) {
        return toBuilder().toggles(newToggles).build();
    }

    public ImplantInstanceRecord withHotkeys(Map<AnatomicaId, Hotkey> newHotkeys) {
        return toBuilder().hotkeys(newHotkeys).build();
    }

    public static Builder builder(UUID instanceId, AnatomicaId implantId, ImplantKind kind, String slotAddress) {
        return new Builder(instanceId, implantId, kind, slotAddress);
    }

    public Builder toBuilder() {
        return toBuilder(instanceId);
    }

    private Builder toBuilder(UUID newInstanceId) {
        return builder(newInstanceId, implantId, kind, slotAddress)
                .origin(origin)
                .installedWorldTime(installedWorldTime)
                .installedPlayTime(installedPlayTime)
                .inactiveReasons(inactiveReasons)
                .charge(charge)
                .maturation(maturation)
                .abilityCooldowns(abilityCooldowns)
                .storedItem(storedItem)
                .toggles(toggles)
                .hotkeys(hotkeys)
                .variant(variant);
    }

    /** Builds a record; unset optional fields stay empty. */
    public static final class Builder {
        private final UUID instanceId;
        private final AnatomicaId implantId;
        private final ImplantKind kind;
        private final String slotAddress;
        private Optional<OriginRecord> origin = Optional.empty();
        private long installedWorldTime;
        private long installedPlayTime;
        private Map<AnatomicaId, Long> inactiveReasons = Map.of();
        private double charge;
        private Map<String, MaturationRecord> maturation = Map.of();
        private Map<AnatomicaId, Long> abilityCooldowns = Map.of();
        private Optional<StoredItem> storedItem = Optional.empty();
        private Map<AnatomicaId, Boolean> toggles = Map.of();
        private Map<AnatomicaId, Hotkey> hotkeys = Map.of();
        private Optional<String> variant = Optional.empty();

        private Builder(UUID instanceId, AnatomicaId implantId, ImplantKind kind, String slotAddress) {
            this.instanceId = instanceId;
            this.implantId = implantId;
            this.kind = kind;
            this.slotAddress = slotAddress;
        }

        public Builder origin(Optional<OriginRecord> origin) {
            this.origin = origin;
            return this;
        }

        public Builder installedWorldTime(long installedWorldTime) {
            this.installedWorldTime = installedWorldTime;
            return this;
        }

        public Builder installedPlayTime(long installedPlayTime) {
            this.installedPlayTime = installedPlayTime;
            return this;
        }

        public Builder inactiveReasons(Map<AnatomicaId, Long> inactiveReasons) {
            this.inactiveReasons = inactiveReasons;
            return this;
        }

        public Builder charge(double charge) {
            this.charge = charge;
            return this;
        }

        public Builder maturation(Map<String, MaturationRecord> maturation) {
            this.maturation = maturation;
            return this;
        }

        public Builder abilityCooldowns(Map<AnatomicaId, Long> abilityCooldowns) {
            this.abilityCooldowns = abilityCooldowns;
            return this;
        }

        public Builder storedItem(Optional<StoredItem> storedItem) {
            this.storedItem = storedItem;
            return this;
        }

        public Builder toggles(Map<AnatomicaId, Boolean> toggles) {
            this.toggles = toggles;
            return this;
        }

        public Builder hotkeys(Map<AnatomicaId, Hotkey> hotkeys) {
            this.hotkeys = hotkeys;
            return this;
        }

        public Builder variant(Optional<String> variant) {
            this.variant = variant;
            return this;
        }

        public ImplantInstanceRecord build() {
            return new ImplantInstanceRecord(instanceId, implantId, kind, slotAddress, origin, installedWorldTime,
                    installedPlayTime, inactiveReasons, charge, maturation, abilityCooldowns, storedItem, toggles,
                    hotkeys, variant);
        }
    }
}
