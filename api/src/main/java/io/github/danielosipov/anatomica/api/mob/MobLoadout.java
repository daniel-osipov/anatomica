package io.github.danielosipov.anatomica.api.mob;

import io.github.danielosipov.anatomica.api.body.SlotAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * The body a mob gets: missing parts and implants, no chances left to roll. Immutable.
 *
 * {@snippet :
 * MobLoadout loadout = MobLoadout.builder()
 *         .missing(BodyParts.RIGHT_ARM)
 *         .implant(MobLoadout.Implant.of(CYBER_ARM).onto(BodyParts.LEFT_ARM))
 *         .implant(MobLoadout.Implant.of(BATTERY))
 *         .build();
 * }
 *
 * <p>Missing parts apply first, then replacements, then extensions, each in order. An entry that does not fit (unknown
 * implant, no free slot, a failed install condition) is left out, and the rest still applies.
 */
public final class MobLoadout {
    private static final MobLoadout EMPTY = builder().build();

    private final Set<ResourceLocation> missingParts;
    private final List<Implant> implants;

    private MobLoadout(Builder builder) {
        this.missingParts = Collections.unmodifiableSet(new LinkedHashSet<>(builder.missingParts));
        this.implants = List.copyOf(builder.implants);
    }

    /**
     * Returns the loadout that changes nothing.
     *
     * @return an empty loadout
     */
    public static MobLoadout empty() {
        return EMPTY;
    }

    /**
     * Starts an empty loadout.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Starts a loadout from this one.
     *
     * @return a new builder holding this loadout's entries
     */
    public Builder toBuilder() {
        Builder builder = new Builder();
        builder.missingParts.addAll(missingParts);
        builder.implants.addAll(implants);
        return builder;
    }

    /**
     * Returns the parts the mob lacks.
     *
     * @return an unmodifiable set of part IDs
     */
    public Set<ResourceLocation> missingParts() {
        return missingParts;
    }

    /**
     * Returns the implants.
     *
     * @return an unmodifiable list
     */
    public List<Implant> implants() {
        return implants;
    }

    /**
     * Returns whether this loadout changes nothing.
     *
     * @return {@code true} without missing parts and implants
     */
    public boolean isEmpty() {
        return missingParts.isEmpty() && implants.isEmpty();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof MobLoadout other && missingParts.equals(other.missingParts)
                && implants.equals(other.implants);
    }

    @Override
    public int hashCode() {
        return Objects.hash(missingParts, implants);
    }

    @Override
    public String toString() {
        return "MobLoadout[missingParts=" + missingParts + ", implants=" + implants + "]";
    }

    /**
     * One implant of a loadout.
     *
     * @param implantId the implant
     * @param variant the variant, or empty for the base definition
     * @param part the part a replacement replaces; if empty, its first target without a replacement
     * @param slot the slot an extension goes into; if empty, the first free slot it fits
     */
    public record Implant(ResourceLocation implantId, Optional<String> variant, Optional<ResourceLocation> part,
            Optional<SlotAddress.PartSlot> slot) {
        /**
         * Validates record invariants.
         *
         * @throws IllegalArgumentException if both {@code part} and {@code slot} are present
         */
        public Implant {
            Objects.requireNonNull(implantId, "implantId");
            Objects.requireNonNull(variant, "variant");
            Objects.requireNonNull(part, "part");
            Objects.requireNonNull(slot, "slot");
            if (part.isPresent() && slot.isPresent()) {
                throw new IllegalArgumentException("An implant goes onto a part or into a slot, not both");
            }
        }

        /**
         * Creates an entry that goes to the first place it fits.
         *
         * @param implantId the implant
         * @return the entry
         */
        public static Implant of(ResourceLocation implantId) {
            return new Implant(implantId, Optional.empty(), Optional.empty(), Optional.empty());
        }

        /**
         * Returns this entry with a variant.
         *
         * @param variant the variant
         * @return the changed entry
         */
        public Implant withVariant(String variant) {
            return new Implant(implantId, Optional.of(variant), part, slot);
        }

        /**
         * Returns this entry replacing the given part.
         *
         * @param part the part to replace
         * @return the changed entry
         */
        public Implant onto(ResourceLocation part) {
            return new Implant(implantId, variant, Optional.of(part), Optional.empty());
        }

        /**
         * Returns this entry going into the given slot.
         *
         * @param slot a slot on a part or region
         * @return the changed entry
         */
        public Implant into(SlotAddress.PartSlot slot) {
            return new Implant(implantId, variant, Optional.empty(), Optional.of(slot));
        }
    }

    /**
     * Builds a {@link MobLoadout}.
     */
    public static final class Builder {
        private final Set<ResourceLocation> missingParts = new LinkedHashSet<>();
        private final List<Implant> implants = new ArrayList<>();

        private Builder() {}

        /**
         * Adds a part the mob lacks.
         *
         * @param part the part
         * @return this builder
         */
        public Builder missing(ResourceLocation part) {
            missingParts.add(Objects.requireNonNull(part, "part"));
            return this;
        }

        /**
         * Adds an implant.
         *
         * @param implant the implant
         * @return this builder
         */
        public Builder implant(Implant implant) {
            implants.add(Objects.requireNonNull(implant, "implant"));
            return this;
        }

        /**
         * Builds the loadout.
         *
         * @return the loadout
         */
        public MobLoadout build() {
            return new MobLoadout(this);
        }
    }
}
