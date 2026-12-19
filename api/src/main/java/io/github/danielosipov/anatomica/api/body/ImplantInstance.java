package io.github.danielosipov.anatomica.api.body;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/**
 * Read-only snapshot of an installed implant instance.
 *
 * @param instanceId the stable Instance ID
 * @param implantId the implant definition ID
 * @param variant the variant it was installed as (Spec 5.1); empty for the base definition
 * @param kind whether the instance is a replacement or an extension
 * @param address where the instance sits
 * @param origin biological provenance, if the implant carries one
 * @param tags tags of the implant definition, its variant and tag files included (empty if the definition is no longer loaded)
 * @param known whether the implant definition is currently loaded
 * @param attached whether the instance is attached to an existing target or slot
 * @param inactiveReasons why the instance is inactive (Spec 8.4), for example {@link InactiveReasons#DISABLED} or a
 *        mod-defined reason; empty while it may take effect
 * @param disabledUntilWorldTime {@code world_time} at which the {@link InactiveReasons#DISABLED} reason ends; {@code 0}
 *        if not disabled
 * @param installedWorldTime {@code world_time} of installation
 * @param installedPlayTime the holder's {@code play_time} at installation
 */
public record ImplantInstance(
        UUID instanceId,
        ResourceLocation implantId,
        Optional<String> variant,
        ImplantKind kind,
        SlotAddress address,
        Optional<PartOrigin> origin,
        Set<ResourceLocation> tags,
        boolean known,
        boolean attached,
        Set<ResourceLocation> inactiveReasons,
        long disabledUntilWorldTime,
        long installedWorldTime,
        long installedPlayTime
) {
    /**
     * Validates record invariants and copies tags.
     */
    public ImplantInstance {
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(implantId, "implantId");
        Objects.requireNonNull(variant, "variant");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(origin, "origin");
        tags = Set.copyOf(Objects.requireNonNull(tags, "tags"));
        inactiveReasons = Collections.unmodifiableSet(new LinkedHashSet<>(
                Objects.requireNonNull(inactiveReasons, "inactiveReasons")));
    }

    /**
     * Returns whether the instance currently takes effect: attached and without inactive reasons. Only active instances
     * provide functions, effects, attributes and abilities.
     *
     * @return {@code true} if active
     */
    public boolean active() {
        return attached && inactiveReasons.isEmpty();
    }

    /**
     * Returns whether the instance has at least one inactive reason.
     *
     * @return {@code true} if inactive
     */
    public boolean inactive() {
        return !inactiveReasons.isEmpty();
    }

    /**
     * Returns whether the instance is temporarily disabled.
     *
     * @return {@code true} if {@link #inactiveReasons()} contains {@link InactiveReasons#DISABLED}
     * @deprecated check {@link #inactiveReasons()} or {@link #active()}; removed in 1.0
     */
    @Deprecated
    public boolean disabled() {
        return inactiveReasons.contains(InactiveReasons.DISABLED);
    }

    /**
     * Checks whether the implant definition carries {@code tag}.
     *
     * @param tag the tag identifier
     * @return {@code true} if the tag is present
     */
    public boolean hasTag(ResourceLocation tag) {
        Objects.requireNonNull(tag, "tag");
        return tags.contains(tag);
    }
}
