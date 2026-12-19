package io.github.danielosipov.anatomica.core.deficit;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.SkinConfig;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.Set;

/**
 * A built-in consequence block that only deficit rules may use (Spec 9.2). Numeric tuning lives in the rule JSON or in
 * {@code model/*.json}.
 */
public sealed interface DeficitConsequence {
    /** A lateral side, or both. */
    enum Side {
        LEFT, RIGHT, BOTH;

        public static Side fromWire(String value) {
            return switch (value) {
                case "left" -> LEFT;
                case "right" -> RIGHT;
                case "both" -> BOTH;
                default -> throw new IllegalArgumentException("Expected \"left\", \"right\" or \"both\"");
            };
        }

        public boolean covers(Side side) {
            return this == BOTH || this == side;
        }

        public String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Armor slots a deficit can lock (items are moved to the inventory, Spec 9.9). */
    enum EquipmentSlot {
        HEAD, CHEST, LEGS, FEET, OFFHAND;

        public static EquipmentSlot fromWire(String value) {
            for (EquipmentSlot slot : values()) {
                if (slot.wireName().equals(value)) {
                    return slot;
                }
            }
            throw new IllegalArgumentException("Expected \"head\", \"chest\", \"legs\", \"feet\" or \"offhand\"");
        }

        public String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Sections of {@code model/hopping.json}. */
    enum LocomotionProfile {
        ONE_LEG_MISSING, BOTH_LEGS_MISSING;

        public static LocomotionProfile fromWire(String value) {
            return switch (value) {
                case "one_leg_missing" -> ONE_LEG_MISSING;
                case "both_legs_missing" -> BOTH_LEGS_MISSING;
                default -> throw new IllegalArgumentException("Expected \"one_leg_missing\" or \"both_legs_missing\"");
            };
        }

        public String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** {@code anatomica:locomotion}: movement tuning from a {@code model/hopping.json} profile (Spec 9.6). */
    record Locomotion(LocomotionProfile profile) implements DeficitConsequence {
        public Locomotion {
            Objects.requireNonNull(profile, "profile");
        }
    }

    /** {@code anatomica:lock_slot}: armor slots emptied into the inventory and kept empty. */
    record LockSlot(Set<EquipmentSlot> slots) implements DeficitConsequence {
        public LockSlot {
            slots = Set.copyOf(slots);
        }
    }

    /**
     * {@code anatomica:missing_hand}: the hand on {@code side} is gone. The main arm moves to the other side (unless
     * the player opts out), and the hand on the missing side can hold nothing (Spec 9.3).
     */
    record MissingHand(Side side) implements DeficitConsequence {
        public MissingHand {
            if (Objects.requireNonNull(side, "side") == Side.BOTH) {
                throw new IllegalArgumentException("missing_hand side must be left or right");
            }
        }
    }

    /** {@code anatomica:block_two_handed}: items in {@code tag} cannot be used. */
    record BlockTwoHanded(AnatomicaId tag) implements DeficitConsequence {
        public BlockTwoHanded {
            Objects.requireNonNull(tag, "tag");
        }
    }

    /** {@code anatomica:armless}: no item use, flat headbutt damage, pickup only into {@code mouthSlot} (Spec 9.4). */
    record Armless(float headbuttDamage, int mouthSlot) implements DeficitConsequence {}

    /** {@code anatomica:no_nutrition}: food grants no hunger or saturation; optionally plain food cannot be eaten. */
    record NoNutrition(boolean blockEating) implements DeficitConsequence {}

    /** {@code anatomica:sight_loss}: the screen half on {@code side} (or all of it) is black (Spec 9.10). */
    record SightLoss(Side side) implements DeficitConsequence {
        public SightLoss {
            Objects.requireNonNull(side, "side");
        }
    }

    /** {@code anatomica:hearing_loss}: one-sided or mono audio, or silence for both (Spec 9.11). */
    record HearingLoss(Side side) implements DeficitConsequence {
        public HearingLoss {
            Objects.requireNonNull(side, "side");
        }
    }

    /**
     * {@code anatomica:lethal}: death after an independent grace period; empty uses
     * {@code model/procedure.json vital_grace_ticks} (Spec 9.7).
     */
    record Lethal(OptionalLong graceTicks) implements DeficitConsequence {
        public Lethal {
            Objects.requireNonNull(graceTicks, "graceTicks");
        }
    }

    /**
     * {@code anatomica:no_breathing}: the holder cannot breathe anywhere, so vanilla drains the air bar and then deals
     * drowning damage (Spec 9.14).
     *
     * @param damage drowning damage per hit; empty keeps the vanilla amount
     * @param respectWaterBreathing whether an active Water Breathing effect still counts as breathing
     */
    record NoBreathing(OptionalDouble damage, boolean respectWaterBreathing) implements DeficitConsequence {
        public NoBreathing {
            Objects.requireNonNull(damage, "damage");
        }
    }

    /**
     * {@code anatomica:damage_taken}: scales incoming damage before armor (Spec 9.13). Every absent value comes from
     * {@code model/skin.json}; an empty list is a value of its own.
     *
     * @param scale factor, finite and at least 0
     * @param damageTypes IDs or {@code #tags} it applies to; an empty list matches all
     * @param exceptDamageTypes IDs or {@code #tags} it never applies to
     */
    record DamageTaken(OptionalDouble scale, Optional<List<String>> damageTypes,
            Optional<List<String>> exceptDamageTypes) implements DeficitConsequence {
        public DamageTaken {
            Objects.requireNonNull(scale, "scale");
            damageTypes = damageTypes.map(List::copyOf);
            exceptDamageTypes = exceptDamageTypes.map(List::copyOf);
        }

        /** This block with its absent values filled from {@code defaults}. */
        public SkinConfig resolve(SkinConfig defaults) {
            return new SkinConfig(scale.orElse(defaults.damageScale()), damageTypes.orElse(defaults.damageTypes()),
                    exceptDamageTypes.orElse(defaults.exceptDamageTypes()));
        }
    }
}
