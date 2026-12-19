package io.github.danielosipov.anatomica.core.deficit;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

/**
 * The combined consequences of a body's active deficit rules, applied in priority order so a higher rule wins where
 * two set the same value (Spec 9.1). Enforcement handlers and client overlays read only this.
 *
 * @param lethal grace ticks per lethal rule (empty = {@code model/procedure.json} default)
 * @param noBreathing the drowning block of the highest active rule that has one (Spec 9.14)
 * @param damageTaken every active damage factor; they multiply (Spec 9.13)
 */
public record DeficitProfile(
        Optional<DeficitConsequence.LocomotionProfile> locomotion,
        Set<DeficitConsequence.EquipmentSlot> lockedSlots,
        Set<DeficitConsequence.Side> missingHands,
        Set<AnatomicaId> twoHandedTags,
        Optional<DeficitConsequence.Armless> armless,
        Optional<DeficitConsequence.NoNutrition> noNutrition,
        Set<DeficitConsequence.Side> sightLoss,
        Set<DeficitConsequence.Side> hearingLoss,
        Map<AnatomicaId, OptionalLong> lethal,
        Optional<DeficitConsequence.NoBreathing> noBreathing,
        List<DeficitConsequence.DamageTaken> damageTaken
) {
    public static final DeficitProfile NONE = new DeficitProfile(Optional.empty(), Set.of(), Set.of(), Set.of(),
            Optional.empty(), Optional.empty(), Set.of(), Set.of(), Map.of(), Optional.empty(), List.of());

    public DeficitProfile {
        Objects.requireNonNull(locomotion, "locomotion");
        lockedSlots = Collections.unmodifiableSet(EnumSet.copyOf(withType(lockedSlots, DeficitConsequence.EquipmentSlot.class)));
        missingHands = Collections.unmodifiableSet(EnumSet.copyOf(withType(missingHands, DeficitConsequence.Side.class)));
        twoHandedTags = Set.copyOf(twoHandedTags);
        Objects.requireNonNull(armless, "armless");
        Objects.requireNonNull(noNutrition, "noNutrition");
        sightLoss = Collections.unmodifiableSet(EnumSet.copyOf(withType(sightLoss, DeficitConsequence.Side.class)));
        hearingLoss = Collections.unmodifiableSet(EnumSet.copyOf(withType(hearingLoss, DeficitConsequence.Side.class)));
        lethal = Collections.unmodifiableMap(new LinkedHashMap<>(lethal));
        Objects.requireNonNull(noBreathing, "noBreathing");
        damageTaken = List.copyOf(damageTaken);
    }

    private static <E extends Enum<E>> Collection<E> withType(Set<E> set, Class<E> type) {
        return set.isEmpty() ? EnumSet.noneOf(type) : set;
    }

    /** The profile of {@code body}'s active deficits; rules missing from {@code rules} are ignored. */
    public static DeficitProfile of(Map<AnatomicaId, DeficitDefinition> rules, EvaluatedBody body) {
        return of(rules, body.activeDeficits());
    }

    /** The profile of {@code active} rule IDs, given in priority order. */
    public static DeficitProfile of(Map<AnatomicaId, DeficitDefinition> rules, Set<AnatomicaId> active) {
        if (active.isEmpty()) {
            return NONE;
        }
        Optional<DeficitConsequence.LocomotionProfile> locomotion = Optional.empty();
        Set<DeficitConsequence.EquipmentSlot> locked = EnumSet.noneOf(DeficitConsequence.EquipmentSlot.class);
        Set<DeficitConsequence.Side> hands = EnumSet.noneOf(DeficitConsequence.Side.class);
        Set<AnatomicaId> twoHanded = new LinkedHashSet<>();
        Optional<DeficitConsequence.Armless> armless = Optional.empty();
        Optional<DeficitConsequence.NoNutrition> noNutrition = Optional.empty();
        Set<DeficitConsequence.Side> sight = EnumSet.noneOf(DeficitConsequence.Side.class);
        Set<DeficitConsequence.Side> hearing = EnumSet.noneOf(DeficitConsequence.Side.class);
        Map<AnatomicaId, OptionalLong> lethal = new LinkedHashMap<>();
        Optional<DeficitConsequence.NoBreathing> noBreathing = Optional.empty();
        List<DeficitConsequence.DamageTaken> damageTaken = new ArrayList<>();
        for (AnatomicaId id : active) {
            DeficitDefinition rule = rules.get(id);
            if (rule == null) {
                continue;
            }
            for (DeficitConsequence c : rule.consequences().values()) {
                switch (c) {
                    case DeficitConsequence.Locomotion l -> locomotion = Optional.of(l.profile());
                    case DeficitConsequence.LockSlot l -> locked.addAll(l.slots());
                    case DeficitConsequence.MissingHand h -> hands.add(h.side());
                    case DeficitConsequence.BlockTwoHanded b -> twoHanded.add(b.tag());
                    case DeficitConsequence.Armless a -> armless = Optional.of(a);
                    case DeficitConsequence.NoNutrition n -> noNutrition = Optional.of(n);
                    case DeficitConsequence.SightLoss s -> addSides(sight, s.side());
                    case DeficitConsequence.HearingLoss h -> addSides(hearing, h.side());
                    case DeficitConsequence.Lethal l -> lethal.putIfAbsent(id, l.graceTicks());
                    case DeficitConsequence.NoBreathing b -> noBreathing = Optional.of(b);
                    case DeficitConsequence.DamageTaken d -> damageTaken.add(d);
                }
            }
        }
        return new DeficitProfile(locomotion, locked, hands, twoHanded, armless, noNutrition, sight, hearing, lethal,
                noBreathing, damageTaken);
    }

    private static void addSides(Set<DeficitConsequence.Side> sides, DeficitConsequence.Side side) {
        if (side == DeficitConsequence.Side.BOTH) {
            sides.add(DeficitConsequence.Side.LEFT);
            sides.add(DeficitConsequence.Side.RIGHT);
        } else {
            sides.add(side);
        }
    }

    public boolean legless() {
        return locomotion.orElse(null) == DeficitConsequence.LocomotionProfile.BOTH_LEGS_MISSING;
    }

    /** Whether the screen half on {@code side} is black ({@code BOTH}: the whole screen). */
    public boolean sightLost(DeficitConsequence.Side side) {
        return side == DeficitConsequence.Side.BOTH ? sightLoss.size() == 2 : sightLoss.contains(side);
    }

    /** Whether hearing on {@code side} is lost ({@code BOTH}: complete silence). */
    public boolean hearingLost(DeficitConsequence.Side side) {
        return side == DeficitConsequence.Side.BOTH ? hearingLoss.size() == 2 : hearingLoss.contains(side);
    }

    public boolean isEmpty() {
        return equals(NONE);
    }
}
