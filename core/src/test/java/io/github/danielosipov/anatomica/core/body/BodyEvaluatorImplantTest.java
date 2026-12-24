package io.github.danielosipov.anatomica.core.body;

import static io.github.danielosipov.anatomica.core.TestFixtures.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BodyEvaluatorImplantTest {
    private static final AnatomicaDataPack PACK = pack();
    private static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID ARM = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID BLADE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID HOST = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003");
    private static final UUID DOWN = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000004");
    private static final UUID HEART2 = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000005");
    private static final UUID EAR = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000006");

    private static ImplantInstanceRecord inst(UUID id, AnatomicaId implant, ImplantKind kind, SlotAddress addr) {
        return new ImplantInstanceRecord(id, implant, kind, addr.toString(), Optional.empty(), 0L, 0L, 0L, 0.0, Map.of());
    }

    private static BodyState state(Map<AnatomicaId, PartRecord> parts, ImplantInstanceRecord... implants) {
        Map<UUID, ImplantInstanceRecord> m = new LinkedHashMap<>();
        for (ImplantInstanceRecord i : implants) {
            m.put(i.instanceId(), i);
        }
        return new BodyState(BodyState.FORMAT_VERSION, parts, Map.of(), m, 0L, 0L, Map.of(), Map.of());
    }

    private static PartRecord replacedBy(UUID id) {
        return new PartRecord(CorePartState.REPLACED, OriginRecord.SELF, Optional.of(id), Map.of());
    }

    private static EvaluatedBody eval(BodyState s) {
        return BodyEvaluator.evaluate(s, PACK, OWNER);
    }

    @Test
    void appearanceListsOnlyActiveVisualImplantsOnTheirHostPart() {
        UUID dangling = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000007");
        ImplantInstanceRecord disabledBlade = new ImplantInstanceRecord(BLADE, ARM_BLADE, ImplantKind.EXTENSION,
                new SlotAddress.ImplantSlot(ARM, "forearm").toString(), Optional.empty(), 0L, 0L, 5L, 0.0, Map.of());
        BodyState s = state(Map.of(CoreIds.RIGHT_ARM, replacedBy(ARM), CoreIds.LEFT_EAR, replacedBy(EAR)),
                inst(ARM, CYBER_ARM, ImplantKind.REPLACEMENT, new SlotAddress.PartTarget(CoreIds.RIGHT_ARM)),
                disabledBlade,
                inst(HOST, HOST_ORGAN, ImplantKind.EXTENSION, new SlotAddress.PartSlot(CoreIds.TORSO, "a")),
                inst(DOWN, SECONDARY_HEART, ImplantKind.EXTENSION, new SlotAddress.ImplantSlot(HOST, "downstream")),
                inst(EAR, DEAF_EAR, ImplantKind.REPLACEMENT, new SlotAddress.PartTarget(CoreIds.LEFT_EAR)),
                inst(dangling, ARM_BLADE, ImplantKind.EXTENSION, new SlotAddress.ImplantSlot(HEART2, "nowhere")));

        BodyAppearance appearance = eval(s).appearance();

        assertEquals(Set.of(
                new VisibleImplantAppearance(ARM_BLADE, Optional.empty(), CoreIds.RIGHT_ARM, Optional.of("forearm"),
                        BodySide.RIGHT, true),
                new VisibleImplantAppearance(SECONDARY_HEART, Optional.empty(), CoreIds.TORSO, Optional.of("downstream"),
                        BodySide.NONE, false),
                new VisibleImplantAppearance(DEAF_EAR, Optional.empty(), CoreIds.LEFT_EAR, Optional.empty(), BodySide.LEFT, false)),
                Set.copyOf(appearance.visibleImplants()),
                "cyber_arm and host_organ have no visual block; the dangling blade is inactive");
        assertEquals(3, appearance.visibleImplants().size());
        assertTrue(BodyAppearance.naturalDefault(PACK.schema()).visibleImplants().isEmpty());
    }

    @Test
    void naturalBodyExposesPatchedPartAndRegionSlots() {
        EvaluatedBody body = eval(BodyState.empty());
        assertEquals(Set.of(
                new SlotAddress.PartSlot(CoreIds.TORSO, "a"),
                new SlotAddress.PartSlot(CoreIds.TORSO, "b"),
                new SlotAddress.PartSlot(CoreIds.RIGHT_ARM, "skin")), body.availableSlots().keySet());
        assertEquals(TORSO_MOUNT, body.availableSlots().get(new SlotAddress.PartSlot(CoreIds.TORSO, "a")).category().orElseThrow());
    }

    @Test
    void replacementSwapsNaturalSlotsForProvidedSlotsAndInheritsFunctions() {
        BodyState s = state(Map.of(CoreIds.RIGHT_ARM, replacedBy(ARM)),
                inst(ARM, CYBER_ARM, ImplantKind.REPLACEMENT, new SlotAddress.PartTarget(CoreIds.RIGHT_ARM)),
                inst(BLADE, ARM_BLADE, ImplantKind.EXTENSION, new SlotAddress.ImplantSlot(ARM, "forearm")));
        EvaluatedBody body = eval(s);

        assertFalse(body.availableSlots().containsKey(new SlotAddress.PartSlot(CoreIds.RIGHT_ARM, "skin")));
        assertTrue(body.availableSlots().containsKey(new SlotAddress.ImplantSlot(ARM, "forearm")));
        assertTrue(body.availableSlots().containsKey(new SlotAddress.ImplantSlot(ARM, "wrist")));
        assertTrue(body.functions().contains(CoreIds.RIGHT_HAND));
        assertEquals(Set.of(ARM, BLADE), body.activeInstanceIds());
    }

    @Test
    void implantProvidedSlotsChainAndDanglingExtensionsAreInactive() {
        BodyState chain = state(Map.of(),
                inst(HOST, HOST_ORGAN, ImplantKind.EXTENSION, new SlotAddress.PartSlot(CoreIds.TORSO, "a")),
                inst(DOWN, SECONDARY_HEART, ImplantKind.EXTENSION, new SlotAddress.ImplantSlot(HOST, "downstream")));
        EvaluatedBody body = eval(chain);
        assertTrue(body.availableSlots().containsKey(new SlotAddress.ImplantSlot(HOST, "downstream")));
        assertEquals(Set.of(HOST, DOWN), body.activeInstanceIds());

        BodyState dangling = state(Map.of(),
                inst(DOWN, SECONDARY_HEART, ImplantKind.EXTENSION, new SlotAddress.ImplantSlot(HOST, "downstream")));
        BodyState noHeart = dangling.withPartState(PACK.schema(), CoreIds.HEART, CorePartState.MISSING);
        EvaluatedBody danglingBody = eval(noHeart);
        assertEquals(Set.of(), danglingBody.activeInstanceIds());
        assertFalse(danglingBody.functions().contains(CoreIds.CIRCULATION), "Dangling extension provides nothing");
    }

    @Test
    void extensionProvidesFunctionAndOptOutReplacementDropsDefaults() {
        BodyState s = state(Map.of(CoreIds.LEFT_EAR, replacedBy(EAR)),
                inst(HEART2, SECONDARY_HEART, ImplantKind.EXTENSION, new SlotAddress.PartSlot(CoreIds.TORSO, "b")),
                inst(EAR, DEAF_EAR, ImplantKind.REPLACEMENT, new SlotAddress.PartTarget(CoreIds.LEFT_EAR)))
                .withPartState(PACK.schema(), CoreIds.HEART, CorePartState.MISSING);
        EvaluatedBody body = eval(s);
        assertTrue(body.functions().contains(CoreIds.CIRCULATION), "Secondary heart keeps circulation");
        assertFalse(body.functions().contains(CoreIds.LEFT_HEARING), "inherit_functions=false");
        assertEquals(CorePartState.REPLACED, body.part(CoreIds.LEFT_EAR).orElseThrow().state());
    }

    @Test
    void unknownImplantsAreIgnoredButKeepOccupyingTheirSlot() {
        UUID ghost = UUID.randomUUID();
        BodyState s = state(Map.of(),
                inst(ghost, AnatomicaId.of("gone", "thing"), ImplantKind.EXTENSION, new SlotAddress.PartSlot(CoreIds.TORSO, "a")));
        EvaluatedBody body = eval(s);
        assertEquals(Set.of(), body.activeInstanceIds());
        assertTrue(body.isUnmodified(Set.of()), "Unknown implants are ignored (Spec 19.2)");
        assertEquals(Set.of(new SlotAddress.PartSlot(CoreIds.TORSO, "a")), body.occupiedSlots());
    }
    @Test
    void disabledImplantsProvideNoFunctionsButKeepSlotsAndStayAttached() {
        BodyState s = state(Map.of(CoreIds.RIGHT_ARM, replacedBy(ARM), CoreIds.HEART,
                        new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), Map.of())),
                inst(ARM, CYBER_ARM, ImplantKind.REPLACEMENT, new SlotAddress.PartTarget(CoreIds.RIGHT_ARM))
                        .withDisabledUntilWorldTime(500L),
                inst(BLADE, ARM_BLADE, ImplantKind.EXTENSION, new SlotAddress.ImplantSlot(ARM, "forearm")),
                inst(HEART2, SECONDARY_HEART, ImplantKind.EXTENSION, new SlotAddress.PartSlot(CoreIds.TORSO, "a"))
                        .withDisabledUntilWorldTime(500L));
        EvaluatedBody body = eval(s);

        assertFalse(body.functions().contains(CoreIds.RIGHT_HAND), "disabled replacement loses inherited functions");
        assertFalse(body.functions().contains(CoreIds.CIRCULATION), "disabled extension provides no function");
        assertTrue(body.availableSlots().containsKey(new SlotAddress.ImplantSlot(ARM, "forearm")), "slots stay");
        assertEquals(Set.of(ARM, BLADE, HEART2), body.activeInstanceIds(), "disabled hardware stays attached");
        assertEquals(Set.of(ARM, HEART2), body.inactiveInstanceIds());
        assertTrue(body.isEffective(BLADE));
        assertFalse(body.isEffective(ARM));
    }
}
