package io.github.danielosipov.anatomica.core.procedure;

import static io.github.danielosipov.anatomica.core.M3Fixtures.BATTERY;
import static io.github.danielosipov.anatomica.core.M3Fixtures.DISCHARGE;
import static io.github.danielosipov.anatomica.core.M3Fixtures.GLAND;
import static io.github.danielosipov.anatomica.core.M3Fixtures.clock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.M3Fixtures;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.MaturationRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantCarry;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.implant.StoredItem;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Installed instances keep their source item and carry their state on it (Spec 15.1). */
class ImplantRoundTripTest {
    static final AnatomicaDataPack PACK = M3Fixtures.pack();
    static final ProcedureEngine ENGINE = new ProcedureEngine(PACK);
    static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final UUID FIRST = new UUID(1L, 1L);
    static final UUID SECOND = new UUID(2L, 2L);
    static final SlotAddress A = new SlotAddress.PartSlot(CoreIds.TORSO, "a");
    static final StoredItem ITEM = StoredItem.of(JsonParser.parseString(
            "{\"id\":\"cyber:battery_cell\",\"count\":1,\"components\":{\"minecraft:custom_name\":\"\\\"Spare\\\"\"}}"));

    static ProcedureResult commit(BodyState state, BodyClock clock, ProcedureStep step) {
        ProcedureResult r = ENGINE.commit(state, OWNER, new ProcedurePlan(List.of(step)), false, clock);
        assertTrue(r.ok(), r.messages().toString());
        return r;
    }

    static ProcedureStep remove(UUID id) {
        return new ProcedureStep.RemoveExtension(new InstanceRef.ById(id));
    }

    @Test
    void removalCarriesItemCooldownsAndHotkeysAndReinstallRestoresThem() {
        ItemPayload.Implant source = new ItemPayload.Implant(BATTERY, Optional.empty(), Optional.empty(), Optional.of(ITEM),
                ImplantCarry.EMPTY);
        BodyState installed = commit(BodyState.empty(), clock(0L, 0L), new ProcedureStep.AddExtension(source, A, FIRST))
                .state();
        assertEquals(Optional.of(ITEM), installed.implants().get(FIRST).storedItem());
        Map<AnatomicaId, Hotkey> keys = Map.of(DISCHARGE, Hotkey.parse("ctrl+g"));
        BodyState bound = installed.withImplant(installed.implants().get(FIRST).withHotkeys(keys));
        AnatomicaId discharge = DISCHARGE;
        BodyState cooling = bound.withImplant(bound.implants().get(FIRST).withAbilityCooldowns(
                Map.of(discharge, 140L, AnatomicaId.of("ex", "expired"), 90L)));

        ProcedureResult removed = commit(cooling, clock(100L, 100L), remove(FIRST));
        ItemPayload.Implant out = (ItemPayload.Implant) removed.emitted().getFirst();

        assertEquals(Optional.of(ITEM), out.item(), "the source item comes back");
        assertEquals(Map.of(discharge, 140L), out.carry().cooldownsReadyAt(), "only running cooldowns travel");
        assertEquals(keys, out.carry().hotkeys());

        BodyState back = commit(removed.state(), clock(120L, 120L), new ProcedureStep.AddExtension(out, A, SECOND))
                .state();
        ImplantInstanceRecord reinstalled = back.implants().get(SECOND);
        assertEquals(Map.of(discharge, 140L), reinstalled.abilityCooldowns(),
                "reinstalling cannot refresh a cooldown");
        assertEquals(Optional.of(ITEM), reinstalled.storedItem());
        assertEquals(keys, reinstalled.hotkeys());
    }

    @Test
    void maturationIsFrozenWhileOutOfTheBody() {
        ItemPayload.Implant gland = new ItemPayload.Implant(GLAND, Optional.empty());
        BodyState installed = commit(BodyState.empty(), clock(0L, 0L), new ProcedureStep.AddExtension(gland, A, FIRST))
                .state();

        ItemPayload.Implant out = (ItemPayload.Implant) commit(installed, clock(30L, 120L), remove(FIRST))
                .emitted().getFirst();
        assertEquals(Map.of("seed", new ImplantCarry.CarriedMaturation(120L, 0),
                "plain", new ImplantCarry.CarriedMaturation(30L, 0)), out.carry().maturation());

        BodyState back = commit(BodyState.empty(), clock(5_000L, 9_000L), new ProcedureStep.AddExtension(out, A, SECOND))
                .state();
        assertEquals(Map.of("seed", new MaturationRecord(5_000L, 9_000L, 120L, 0),
                        "plain", new MaturationRecord(5_000L, 9_000L, 30L, 0)),
                back.implants().get(SECOND).maturation(), "progress resumes where it stopped");
    }

    @Test
    void slotHotkeysOfOldItemsAreIgnored() {
        assertEquals(ImplantCarry.EMPTY, ImplantCarry.fromJson(
                com.google.gson.JsonParser.parseString("{\"hotkeys\":{\"0\":\"ex:discharge\"}}").getAsJsonObject()));
    }

    @Test
    void inactiveReasonsAndTogglesTravelWithTheItem() {
        AnatomicaId emp = AnatomicaId.of("ex", "emp");
        AnatomicaId lens = AnatomicaId.of("ex", "lens");
        BodyState installed = commit(BodyState.empty(), clock(0L, 0L),
                new ProcedureStep.AddExtension(new ItemPayload.Implant(BATTERY, Optional.empty()), A, FIRST)).state();
        BodyState marked = installed.withImplant(installed.implants().get(FIRST)
                .withInactiveReasons(Map.of(CoreIds.DISABLED_REASON, 300L, emp, 0L, AnatomicaId.of("ex", "old"), 50L))
                .withToggles(Map.of(lens, false)));

        ItemPayload.Implant out = (ItemPayload.Implant) commit(marked, clock(100L, 100L), remove(FIRST))
                .emitted().getFirst();
        assertEquals(Map.of(CoreIds.DISABLED_REASON, 300L, emp, 0L), out.carry().inactiveReasons(),
                "running and open reasons travel, expired ones do not");
        assertEquals(Map.of(lens, false), out.carry().toggles());

        ImplantInstanceRecord early = commit(BodyState.empty(), clock(120L, 120L),
                new ProcedureStep.AddExtension(out, A, SECOND)).state().implants().get(SECOND);
        assertEquals(Map.of(CoreIds.DISABLED_REASON, 300L, emp, 0L), early.inactiveReasons(),
                "reinstalling cannot clear a reason");
        assertEquals(Map.of(lens, false), early.toggles());
        ImplantInstanceRecord late = commit(BodyState.empty(), clock(400L, 400L),
                new ProcedureStep.AddExtension(out, A, SECOND)).state().implants().get(SECOND);
        assertEquals(Map.of(emp, 0L), late.inactiveReasons(), "a reason that ran out on the item is gone");
    }

    @Test
    void carryRoundTripsThroughJson() {
        ImplantCarry carry = new ImplantCarry(Map.of("seed", new ImplantCarry.CarriedMaturation(120L, 1)),
                Map.of(DISCHARGE, 140L), Map.of(DISCHARGE, Hotkey.parse("mouse5")),
                Map.of(CoreIds.DISABLED_REASON, 300L, AnatomicaId.of("ex", "emp"), 0L),
                Map.of(AnatomicaId.of("ex", "lens"), false));
        assertEquals(carry, ImplantCarry.fromJson(ImplantCarry.toJson(carry)));
        assertEquals(ImplantCarry.EMPTY, ImplantCarry.fromJson(ImplantCarry.toJson(ImplantCarry.EMPTY)));
        assertTrue(ImplantCarry.EMPTY.isEmpty());
    }
}
