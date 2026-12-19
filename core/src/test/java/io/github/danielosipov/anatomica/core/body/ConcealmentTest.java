package io.github.danielosipov.anatomica.core.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.effect.EffectBlock.Conceal;
import io.github.danielosipov.anatomica.core.effect.EffectBlock.ShowAs;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConcealmentTest {
    static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final UUID ARM = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final UUID BLADE = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    static final UUID HEART = UUID.fromString("00000000-0000-0000-0000-0000000000a3");
    static final UUID EAR = UUID.fromString("00000000-0000-0000-0000-0000000000a4");
    static final AnatomicaDataPack PACK = TestFixtures.pack();

    private static ImplantInstanceRecord inst(UUID id, AnatomicaId implant, ImplantKind kind, SlotAddress at) {
        return new ImplantInstanceRecord(id, implant, kind, at.toString(), Optional.empty(), 0L, 0L, 0L, 0.0, Map.of());
    }

    /** Left arm: cyberarm with a visible blade. Left ear: a visible replacement. Torso: a visible second heart. */
    private static BodyAppearance cyborg() {
        Map<UUID, ImplantInstanceRecord> implants = new LinkedHashMap<>();
        implants.put(ARM, inst(ARM, TestFixtures.CYBER_ARM, ImplantKind.REPLACEMENT,
                new SlotAddress.PartTarget(CoreIds.LEFT_ARM)));
        implants.put(BLADE, inst(BLADE, TestFixtures.ARM_BLADE, ImplantKind.EXTENSION,
                new SlotAddress.ImplantSlot(ARM, "forearm")));
        implants.put(HEART, inst(HEART, TestFixtures.SECONDARY_HEART, ImplantKind.EXTENSION,
                new SlotAddress.PartSlot(CoreIds.TORSO, "a")));
        implants.put(EAR, inst(EAR, TestFixtures.DEAF_EAR, ImplantKind.REPLACEMENT,
                new SlotAddress.PartTarget(CoreIds.LEFT_EAR)));
        Map<AnatomicaId, PartRecord> parts = Map.of(
                CoreIds.LEFT_ARM, new PartRecord(CorePartState.REPLACED, OriginRecord.SELF, Optional.of(ARM), Map.of()),
                CoreIds.LEFT_EAR, new PartRecord(CorePartState.REPLACED, OriginRecord.SELF, Optional.of(EAR), Map.of()));
        return BodyEvaluator.evaluate(new BodyState(BodyState.FORMAT_VERSION, parts, Map.of(), implants, 0L, 0L,
                Map.of(), Map.of()), PACK, OWNER).appearance();
    }

    private static BodyAppearance missing(AnatomicaId... ids) {
        BodyState state = BodyState.empty();
        for (AnatomicaId id : ids) {
            state = state.withPartState(PACK.schema(), id, CorePartState.MISSING);
        }
        return BodyEvaluator.evaluate(state, PACK, OWNER).appearance();
    }

    private static List<AnatomicaId> implants(BodyAppearance appearance) {
        return appearance.visibleImplants().stream().map(VisibleImplantAppearance::implantId).toList();
    }

    @Test
    void nothingToConcealKeepsTheAppearance() {
        BodyAppearance full = cyborg();
        assertSame(full, Concealment.apply(full, List.of(), PACK));
        assertEquals(List.of(TestFixtures.ARM_BLADE, TestFixtures.SECONDARY_HEART, TestFixtures.DEAF_EAR), implants(full));
    }

    @Test
    void implantsMatchByIdOrTagAndReplacedLimbsWithThem() {
        BodyAppearance byId = Concealment.apply(cyborg(),
                List.of(new Conceal(List.of("ex:secondary_heart"), Set.of(), ShowAs.NATURAL)), PACK);
        assertEquals(List.of(TestFixtures.ARM_BLADE, TestFixtures.DEAF_EAR), implants(byId));
        assertEquals(CorePartState.REPLACED, byId.visibleParts().get(CoreIds.LEFT_ARM).state());

        BodyAppearance byTag = Concealment.apply(cyborg(),
                List.of(new Conceal(List.of("#ex:mechanical"), Set.of(), ShowAs.NATURAL)), PACK);
        assertEquals(List.of(TestFixtures.SECONDARY_HEART, TestFixtures.DEAF_EAR), implants(byTag));
        assertEquals(CorePartState.NATURAL, byTag.visibleParts().get(CoreIds.LEFT_ARM).state(),
                "a limb replaced by a matching implant is concealed with it");
    }

    @Test
    void aNaturalLookingPartRevealsNothingAboutItsReplacement() {
        BodyAppearance shown = Concealment.apply(cyborg(),
                List.of(new Conceal(List.of(), Set.of(CoreIds.LEFT_ARM, CoreIds.LEFT_EAR), ShowAs.NATURAL)), PACK);
        assertEquals(new VisiblePartAppearance(CorePartState.NATURAL, OriginRecord.SELF, Optional.empty(),
                Optional.empty()), shown.visibleParts().get(CoreIds.LEFT_ARM));
        assertEquals(List.of(TestFixtures.ARM_BLADE, TestFixtures.SECONDARY_HEART), implants(shown),
                "the ear replacement leaves with its part; an attachment needs its own entry");
    }

    @Test
    void aHiddenPartLooksMissingAndTakesItsAttachmentsAlong() {
        BodyAppearance shown = Concealment.apply(cyborg(),
                List.of(new Conceal(List.of(), Set.of(CoreIds.LEFT_ARM), ShowAs.HIDDEN)), PACK);
        assertTrue(shown.isPartMissing(CoreIds.LEFT_ARM));
        assertEquals(Optional.empty(), shown.visibleParts().get(CoreIds.LEFT_ARM).replacementId());
        assertEquals(List.of(TestFixtures.SECONDARY_HEART, TestFixtures.DEAF_EAR), implants(shown),
                "nothing may float where the arm was");
        assertFalse(shown.legless());
    }

    @Test
    void hiddenWinsOverNatural() {
        Conceal natural = new Conceal(List.of(), Set.of(CoreIds.LEFT_ARM), ShowAs.NATURAL);
        Conceal hidden = new Conceal(List.of(), Set.of(CoreIds.LEFT_ARM), ShowAs.HIDDEN);
        assertTrue(Concealment.apply(cyborg(), List.of(natural, hidden), PACK).isPartMissing(CoreIds.LEFT_ARM));
        assertTrue(Concealment.apply(cyborg(), List.of(hidden, natural), PACK).isPartMissing(CoreIds.LEFT_ARM));
    }

    @Test
    void concealedLegsKeepTheRealHitboxButNotTheLoweredModel() {
        BodyAppearance full = missing(CoreIds.LEFT_LEG, CoreIds.RIGHT_LEG);
        assertTrue(full.legless());
        assertTrue(full.lowered());

        BodyAppearance shown = Concealment.apply(full,
                List.of(new Conceal(List.of(), Set.of(CoreIds.LEFT_LEG), ShowAs.NATURAL)), PACK);
        assertTrue(shown.legless(), "the hitbox is gameplay-relevant and not concealed (Spec 11.6)");
        assertFalse(shown.lowered(), "a leg that reaches the ground");
        assertTrue(shown.isPartMissing(CoreIds.RIGHT_LEG));

        assertTrue(Concealment.apply(full, List.of(new Conceal(List.of(), Set.of(CoreIds.LEFT_ARM), ShowAs.NATURAL)), PACK)
                .lowered());
    }

    @Test
    void theSkinlessLookCanBeConcealed() {
        BodyAppearance full = missing(CoreIds.SKIN);
        assertTrue(full.skinless(), "Spec 11.7");
        assertFalse(missing(CoreIds.HEART).skinless());
        for (ShowAs showAs : ShowAs.values()) {
            assertFalse(Concealment.apply(full, List.of(new Conceal(List.of(), Set.of(CoreIds.SKIN), showAs)), PACK).skinless());
        }
        assertTrue(Concealment.apply(full, List.of(new Conceal(List.of(), Set.of(CoreIds.LEFT_ARM), ShowAs.NATURAL)), PACK)
                .skinless());
    }
}
