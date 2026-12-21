package io.github.danielosipov.anatomica.core.death;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import io.github.danielosipov.anatomica.core.implant.Upkeep;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.data.ModelConfigs;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import io.github.danielosipov.anatomica.core.implant.ImplantCarry;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleSupplier;
import org.junit.jupiter.api.Test;

class DeathRouterTest {
    static final AnatomicaDataPack PACK = TestFixtures.pack();
    static final UUID ARM = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final UUID BLADE = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    static final UUID BATTERY = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    static final UUID GHOST = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    static final AnatomicaId ENERGY = AnatomicaId.of("ex", "energy");
    static final AnatomicaId BLINDED = AnatomicaId.of("ex", "blinded");
    static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final UUID HEART = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    static final BodyClock CLOCK = BodyClock.fixed(1_000L, 2_000L);
    static final DoubleSupplier NO_ROLL = () -> {
        throw new AssertionError("an implant without a chance must not roll");
    };

    static ImplantInstanceRecord inst(UUID id, AnatomicaId implant, ImplantKind kind, String slot) {
        return new ImplantInstanceRecord(id, implant, kind, slot, Optional.empty(), 0L, 0L, 500L, 0.0, Map.of());
    }

    static Map<AnatomicaId, Hotkey> hotkey(String ability, String key) {
        return Map.of(AnatomicaId.of("ex", ability), Hotkey.parse(key));
    }

    /** Cyber left arm with a blade in its forearm, a battery in the torso, an unknown implant, and missing eyes. */
    static BodyState body() {
        Map<AnatomicaId, PartRecord> parts = new LinkedHashMap<>();
        parts.put(CoreIds.LEFT_ARM, new PartRecord(CorePartState.REPLACED, OriginRecord.SELF, Optional.of(ARM), Map.of()));
        parts.put(CoreIds.LEFT_EYE, new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), Map.of()));
        parts.put(CoreIds.RIGHT_EYE, new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(),
                Map.of(CoreIds.PERMANENT_MARKER, "")));
        Map<UUID, ImplantInstanceRecord> implants = new LinkedHashMap<>();
        implants.put(ARM, inst(ARM, TestFixtures.CYBER_ARM, ImplantKind.REPLACEMENT, "anatomica:left_arm"));
        implants.put(BLADE, inst(BLADE, TestFixtures.ARM_BLADE, ImplantKind.EXTENSION, ARM + "#forearm")
                .withHotkeys(hotkey("stab", "g")));
        implants.put(BATTERY, inst(BATTERY, TestFixtures.BATTERY, ImplantKind.EXTENSION, "anatomica:torso#a")
                .withHotkeys(hotkey("zap", "ctrl+h")));
        implants.put(GHOST, inst(GHOST, AnatomicaId.of("gone", "x"), ImplantKind.EXTENSION, "anatomica:torso#b"));
        return new BodyState(BodyState.FORMAT_VERSION, parts, Map.of(BLINDED, ""), implants, 10L, 20L, Map.of(),
                Map.of(CoreIds.id("no_circulation"), 40));
    }

    static DeathOutcome route(Map<UUID, DeathRouting> routing, boolean keepInventory, boolean corpse, boolean voidDeath) {
        return DeathRouter.route(body(), PACK, routing, keepInventory, corpse, voidDeath, OWNER, CLOCK);
    }

    @Test
    void defaultsFollowKeepInventoryAndSkipUnknownImplants() {
        assertEquals(Map.of(ARM, DeathRouting.KEEP, BLADE, DeathRouting.KEEP, BATTERY, DeathRouting.KEEP),
                DeathRouter.defaults(body(), PACK, true, NO_ROLL));
        assertEquals(Map.of(ARM, DeathRouting.CORPSE, BLADE, DeathRouting.CORPSE, BATTERY, DeathRouting.CORPSE),
                DeathRouter.defaults(body(), PACK, false, NO_ROLL));
    }

    /** {@code PACK} with another {@code on_death} for the battery and another {@code keep_implants}. */
    static AnatomicaDataPack packWith(OnDeath battery, DeathConfig.KeepImplants keep) {
        Map<AnatomicaId, ImplantDefinition> implants = new LinkedHashMap<>(PACK.implants());
        implants.put(TestFixtures.BATTERY, ImplantDefinition.builder(TestFixtures.BATTERY, ImplantKind.EXTENSION)
                .onDeath(battery).upkeep(Optional.of(new Upkeep(ENERGY, 1.0, 0, OptionalDouble.empty()))).build());
        return PACK.with(DatapackSections.IMPLANTS, implants).withModels(ModelConfigs.load(Map.of(ModelSections.DEATH,
                TestFixtures.named("death", "{\"keep_implants\":\"" + keep.name().toLowerCase(Locale.ROOT) + "\"}")),
                PACK.models(), e -> fail(e)));
    }

    @Test
    void aFailedChanceDestroysAndASuccessfulOneRoutes() {
        OnDeath chance = new OnDeath(new OnDeath.Entry(DeathRouting.DROP, 0.5), new OnDeath.Entry(DeathRouting.CORPSE, 0.0));
        AnatomicaDataPack pack = packWith(chance, DeathConfig.KeepImplants.FOLLOW_KEEP_INVENTORY);
        assertEquals(DeathRouting.DROP, DeathRouter.defaults(body(), pack, true, () -> 0.49).get(BATTERY));
        assertEquals(DeathRouting.DESTROY, DeathRouter.defaults(body(), pack, true, () -> 0.5).get(BATTERY));
        assertEquals(DeathRouting.DESTROY, DeathRouter.defaults(body(), pack, false, () -> 0.0).get(BATTERY));
        assertThrows(IllegalArgumentException.class, () -> new OnDeath.Entry(DeathRouting.KEEP, 0.5));
        assertThrows(IllegalArgumentException.class, () -> new OnDeath.Entry(DeathRouting.DROP, 1.5));
    }

    @Test
    void keepImplantsPicksTheRoutingButNotThePartStates() {
        OnDeath routes = new OnDeath(DeathRouting.KEEP, DeathRouting.DROP);
        for (boolean rule : new boolean[] {true, false}) {
            Map<DeathConfig.KeepImplants, DeathRouting> expected = Map.of(
                    DeathConfig.KeepImplants.FOLLOW_KEEP_INVENTORY, rule ? DeathRouting.KEEP : DeathRouting.DROP,
                    DeathConfig.KeepImplants.ALWAYS, DeathRouting.KEEP, DeathConfig.KeepImplants.NEVER, DeathRouting.DROP);
            expected.forEach((keep, route) -> {
                AnatomicaDataPack pack = packWith(routes, keep);
                assertEquals(route, DeathRouter.defaults(body(), pack, rule, NO_ROLL).get(BATTERY), keep + " " + rule);
                BodyState respawn = DeathRouter.route(body(), pack, Map.of(), rule, false, false, OWNER, CLOCK).respawnBody();
                assertEquals(route == DeathRouting.KEEP, respawn.implants().containsKey(BATTERY), "unlisted: " + keep);
                assertEquals(rule, respawn.parts().containsKey(CoreIds.LEFT_EYE), "the missing eye follows the game rule");
            });
        }
    }

    @Test
    void aPoolThatCouldNotPowerAnImplantStartsFreshAfterDeath() {
        AnatomicaDataPack pack = packWith(OnDeath.DEFAULT, DeathConfig.KeepImplants.FOLLOW_KEEP_INVENTORY);
        BodyState empty = body().withResources(Map.of(ENERGY, new PoolResourceRecord(0.0, 5L)));
        assertEquals(Set.of(ENERGY), DeathRouter.route(empty, pack, Map.of(), true, false, false, OWNER, CLOCK)
                .respawnBody().resources().keySet());
        BodyState unpowered = empty.withImplant(empty.implants().get(BATTERY)
                .withInactiveReasons(Map.of(CoreIds.UNPOWERED_REASON, 0L)));
        assertEquals(Map.of(), DeathRouter.route(unpowered, pack, Map.of(), true, false, false, OWNER, CLOCK)
                .respawnBody().resources());
    }

    @Test
    void keepInventoryKeepsEverythingButClearsDisablesAndGraceTimers() {
        DeathOutcome out = route(DeathRouter.defaults(body(), PACK, true, NO_ROLL), true, true, false);
        BodyState respawn = out.respawnBody();
        assertEquals(body().parts(), respawn.parts());
        assertEquals(body().implants().keySet(), respawn.implants().keySet());
        assertTrue(respawn.implants().values().stream().allMatch(i -> i.disabledUntilWorldTime() == 0L));
        assertTrue(respawn.graceTimers().isEmpty());
        assertEquals(Set.of(BLINDED), respawn.markers().keySet());
        assertEquals(hotkey("stab", "g"), respawn.implants().get(BLADE).hotkeys());
        assertTrue(out.drops().isEmpty());
        assertFalse(out.corpseHasContents(), "nothing routed to the corpse and natural parts stay with the player");
    }

    @Test
    void deathClearsEveryInactiveReasonButKeepsToggles() {
        AnatomicaId emp = AnatomicaId.of("ex", "emp");
        AnatomicaId vision = AnatomicaId.of("ex", "vision");
        BodyState state = body();
        ImplantInstanceRecord battery = state.implants().get(BATTERY)
                .withInactiveReasons(Map.of(emp, 0L, CoreIds.DISABLED_REASON, 500L))
                .withToggles(Map.of(vision, false));
        state = state.withImplant(battery);
        BodyState respawn = DeathRouter.route(state, PACK, DeathRouter.defaults(state, PACK, true, NO_ROLL), true, false, false,
                OWNER, CLOCK).respawnBody();
        assertTrue(respawn.implants().values().stream().noneMatch(ImplantInstanceRecord::inactive));
        assertEquals(Map.of(vision, false), respawn.implants().get(BATTERY).toggles());
    }

    @Test
    void withoutKeepInventoryImplantsAndNaturalPartsGoToTheCorpse() {
        DeathOutcome out = route(DeathRouter.defaults(body(), PACK, false, NO_ROLL), false, true, false);
        BodyState respawn = out.respawnBody();
        assertEquals(Set.of(CoreIds.RIGHT_EYE), respawn.parts().keySet(), "only the permanent missing eye survives");
        assertEquals(CorePartState.MISSING, respawn.parts().get(CoreIds.RIGHT_EYE).state());
        assertEquals(Set.of(GHOST), respawn.implants().keySet(), "unknown implants are preserved");
        assertEquals(Set.of(BLINDED), respawn.markers().keySet(), "markers always survive death");
        assertEquals(10L, respawn.lastProcedureWorldTime());

        BodyState corpse = out.corpseBody().orElseThrow();
        assertTrue(out.corpseHasContents());
        assertEquals(Set.of(ARM, BLADE, BATTERY), corpse.implants().keySet());
        assertEquals(CorePartState.REPLACED, corpse.parts().get(CoreIds.LEFT_ARM).state());
        assertEquals(CorePartState.MISSING, corpse.parts().get(CoreIds.LEFT_EYE).state());
        assertFalse(corpse.parts().containsKey(CoreIds.HEART), "the natural heart is in the corpse, harvestable");
        assertTrue(corpse.graceTimers().isEmpty());
        assertTrue(out.drops().isEmpty());
    }

    @Test
    void corpseFallsBackToDropsAndVoidLosesEverything() {
        DeathOutcome noCorpse = route(DeathRouter.defaults(body(), PACK, false, NO_ROLL), false, false, false);
        assertTrue(noCorpse.corpseBody().isEmpty());
        assertEquals(List.of(new ItemPayload.Implant(TestFixtures.CYBER_ARM, Optional.empty()),
                carrying(TestFixtures.ARM_BLADE, "stab", "g"), carrying(TestFixtures.BATTERY, "zap", "ctrl+h")),
                noCorpse.drops(), "natural parts are never dropped as items; dropped implants carry their hotkeys");
        assertEquals(DeathRouting.DROP, noCorpse.effectiveRouting().get(ARM));

        DeathOutcome voided = route(DeathRouter.defaults(body(), PACK, false, NO_ROLL), false, true, true);
        assertTrue(voided.corpseBody().isEmpty());
        assertTrue(voided.drops().isEmpty());
        assertEquals(Set.of(GHOST), voided.respawnBody().implants().keySet());
    }

    @Test
    void overridesKeepReplacementsAndCascadeToDependents() {
        DeathOutcome kept = route(Map.of(ARM, DeathRouting.KEEP, BLADE, DeathRouting.DROP, BATTERY, DeathRouting.DESTROY),
                false, true, false);
        assertEquals(Set.of(ARM, GHOST), kept.respawnBody().implants().keySet());
        assertEquals(CorePartState.REPLACED, kept.respawnBody().parts().get(CoreIds.LEFT_ARM).state(),
                "a kept replacement keeps its part replaced after the natural reset");
        assertEquals(List.of(carrying(TestFixtures.ARM_BLADE, "stab", "g")), kept.drops());
        assertFalse(kept.corpseBody().orElseThrow().implants().containsKey(BATTERY), "destroyed");
        assertEquals(CorePartState.MISSING, kept.corpseBody().orElseThrow().parts().get(CoreIds.LEFT_ARM).state(),
                "the arm left with the player");

        DeathOutcome cascade = route(Map.of(ARM, DeathRouting.DROP, BLADE, DeathRouting.KEEP, BATTERY, DeathRouting.KEEP),
                true, true, false);
        assertEquals(DeathRouting.DROP, cascade.effectiveRouting().get(BLADE), "the blade leaves with its host arm");
        assertEquals(Set.of(BATTERY, GHOST), cascade.respawnBody().implants().keySet());
        assertEquals(CorePartState.MISSING, cascade.respawnBody().parts().get(CoreIds.LEFT_ARM).state(),
                "with keepInventory a dropped replacement leaves its part missing");
        assertEquals(2, cascade.drops().size());
    }

    static ItemPayload.Implant carrying(AnatomicaId implant, String ability, String key) {
        return new ItemPayload.Implant(implant, Optional.empty(), Optional.empty(), Optional.empty(),
                new ImplantCarry(Map.of(), Map.of(), hotkey(ability, key)));
    }

    static PartRecord missingPart(Map<AnatomicaId, String> markers) {
        return new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), markers);
    }

    @Test
    void keepInventoryRestoresAHeartWhoseReplacementLeft() {
        BodyState state = new BodyState(BodyState.FORMAT_VERSION,
                Map.of(CoreIds.HEART, new PartRecord(CorePartState.REPLACED, OriginRecord.SELF, Optional.of(HEART), Map.of()),
                        CoreIds.LUNGS, missingPart(Map.of()),
                        CoreIds.LEFT_LEG, missingPart(Map.of())),
                Map.of(), Map.of(HEART, inst(HEART, TestFixtures.CYBER_HEART, ImplantKind.REPLACEMENT, "anatomica:heart")),
                0L, 0L, Map.of(), Map.of());

        DeathOutcome out = DeathRouter.route(state, PACK, Map.of(HEART, DeathRouting.DROP), true, false, false,
                OWNER, CLOCK);

        assertEquals(Set.of(CoreIds.LEFT_LEG), out.respawnBody().parts().keySet(),
                "Spec 16.1: heart and lungs come back, the leg does not");
        assertEquals(1, out.drops().size(), "the replacement heart still drops");
    }

    @Test
    void withoutKeepInventoryASlippedPermanentMarkerCannotKeepTheHeartMissing() {
        BodyState state = new BodyState(BodyState.FORMAT_VERSION,
                Map.of(CoreIds.HEART, missingPart(Map.of(CoreIds.PERMANENT_MARKER, "")),
                        CoreIds.LEFT_EYE, missingPart(Map.of(CoreIds.PERMANENT_MARKER, ""))),
                Map.of(), Map.of(), 0L, 0L, Map.of(), Map.of());

        BodyState respawn = DeathRouter.route(state, PACK, Map.of(), false, false, false, OWNER, CLOCK).respawnBody();

        assertEquals(CorePartState.NATURAL, respawn.parts().get(CoreIds.HEART).state());
        assertEquals(Set.of(CoreIds.PERMANENT_MARKER), respawn.parts().get(CoreIds.HEART).markers().keySet());
        assertEquals(CorePartState.MISSING, respawn.parts().get(CoreIds.LEFT_EYE).state(), "non-vital sacrifice stays");
    }

    static BodyState replacedHeart(AnatomicaId implant) {
        return new BodyState(BodyState.FORMAT_VERSION,
                Map.of(CoreIds.HEART, new PartRecord(CorePartState.REPLACED, OriginRecord.SELF, Optional.of(HEART), Map.of())),
                Map.of(), Map.of(HEART, inst(HEART, implant, ImplantKind.REPLACEMENT, "anatomica:heart")),
                0L, 0L, Map.of(), Map.of());
    }

    @Test
    void aKeptReplacementThatLeavesAVitalRuleActiveLeavesLikeADeathWithoutKeepInventory() {
        BodyState state = replacedHeart(TestFixtures.DUD_HEART);

        DeathOutcome withCorpse = DeathRouter.route(state, PACK, Map.of(HEART, DeathRouting.KEEP), true, true, false,
                OWNER, CLOCK);
        assertTrue(withCorpse.respawnBody().parts().isEmpty(), "Spec 16.1: the natural heart comes back");
        assertTrue(withCorpse.respawnBody().implants().isEmpty());
        assertEquals(DeathRouting.CORPSE, withCorpse.effectiveRouting().get(HEART));
        assertEquals(Set.of(HEART), withCorpse.corpseBody().orElseThrow().implants().keySet(),
                "the dud heart goes into the corpse, nothing is lost");

        DeathOutcome withoutCorpse = DeathRouter.route(state, PACK, Map.of(HEART, DeathRouting.KEEP), true, false,
                false, OWNER, CLOCK);
        assertTrue(withoutCorpse.respawnBody().implants().isEmpty());
        assertEquals(1, withoutCorpse.drops().size(), "corpses off: it drops");
    }

    @Test
    void aKeptReplacementThatProvidesTheVitalFunctionStays() {
        DeathOutcome out = DeathRouter.route(replacedHeart(TestFixtures.CYBER_HEART), PACK, Map.of(HEART, DeathRouting.KEEP),
                true, true, false, OWNER, CLOCK);
        assertEquals(Set.of(HEART), out.respawnBody().implants().keySet());
        assertTrue(out.drops().isEmpty());
    }

    @Test
    void mobsDropWhatWouldDropOrEnterACorpseAndLoseTheRest() {
        assertEquals(DeathRouting.CORPSE, DeathRouter.mobDefaults(body(), PACK, NO_ROLL).get(BATTERY));
        assertFalse(DeathRouter.mobDefaults(body(), PACK, NO_ROLL).containsKey(GHOST), "unknown implants have no routing");

        AnatomicaDataPack loot = packWith(new OnDeath(new OnDeath.Entry(DeathRouting.KEEP, 1.0),
                new OnDeath.Entry(DeathRouting.CORPSE, 1.0), new OnDeath.Entry(DeathRouting.DROP, 0.1)),
                DeathConfig.KeepImplants.FOLLOW_KEEP_INVENTORY);
        assertEquals(DeathRouting.DROP, DeathRouter.mobDefaults(body(), loot, () -> 0.09).get(BATTERY));
        assertEquals(DeathRouting.DESTROY, DeathRouter.mobDefaults(body(), loot, () -> 0.1).get(BATTERY));
        assertEquals(DeathRouting.CORPSE, DeathRouter.defaults(body(), loot, false, NO_ROLL).get(BATTERY),
                "the mob route does not touch players");

        List<ItemPayload> drops = DeathRouter.mobDrops(body(), PACK,
                Map.of(ARM, DeathRouting.CORPSE, BLADE, DeathRouting.KEEP, BATTERY, DeathRouting.KEEP), CLOCK);
        assertEquals(List.of(TestFixtures.CYBER_ARM, TestFixtures.ARM_BLADE),
                drops.stream().map(d -> ((ItemPayload.Implant) d).implantId()).toList(),
                "the blade leaves with its arm, the kept battery is lost with the mob");
        assertTrue(DeathRouter.mobDrops(body(), PACK, Map.of(ARM, DeathRouting.DESTROY), CLOCK).isEmpty());
    }
}
