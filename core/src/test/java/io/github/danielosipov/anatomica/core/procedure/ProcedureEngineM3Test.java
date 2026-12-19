package io.github.danielosipov.anatomica.core.procedure;

import static io.github.danielosipov.anatomica.core.M3Fixtures.BATTERY;
import static io.github.danielosipov.anatomica.core.M3Fixtures.CAPACITY;
import static io.github.danielosipov.anatomica.core.M3Fixtures.ENERGY;
import static io.github.danielosipov.anatomica.core.M3Fixtures.GLAND;
import static io.github.danielosipov.anatomica.core.M3Fixtures.SEED;
import static io.github.danielosipov.anatomica.core.M3Fixtures.clock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.M3Fixtures;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.MaturationRecord;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProcedureEngineM3Test {
    static final AnatomicaDataPack PACK = M3Fixtures.pack();
    static final ProcedureEngine ENGINE = new ProcedureEngine(PACK);
    static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final UUID BAT = UUID.fromString("00000000-0000-0000-0000-0000000000ba");
    static final UUID GL = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final SlotAddress A = new SlotAddress.PartSlot(CoreIds.TORSO, "a");
    static final SlotAddress B = new SlotAddress.PartSlot(CoreIds.TORSO, "b");

    static ProcedurePlan plan(ProcedureStep... steps) {
        return new ProcedurePlan(List.of(steps));
    }

    static ProcedureStep.AddExtension add(io.github.danielosipov.anatomica.core.AnatomicaId implant, SlotAddress slot, UUID id) {
        return new ProcedureStep.AddExtension(new ItemPayload.Implant(implant, Optional.empty()), slot, id);
    }

    static BodyState withGland(long world, long play) {
        ProcedureResult r = ENGINE.commit(BodyState.empty(), OWNER, plan(add(GLAND, A, GL)), false, clock(world, play));
        assertTrue(r.ok(), r.messages().toString());
        return r.state();
    }

    @Test
    void installSeedsMaturationCountersAtTheProcedureClock() {
        BodyState s = withGland(1000L, 40L);
        assertEquals(Map.of("seed", new MaturationRecord(1000L, 40L, 0L, 0), "plain", new MaturationRecord(1000L, 40L, 0L, 0)),
                s.implants().get(GL).maturation());
    }

    @Test
    void extractRequiresTheMinStageEmitsTheOutputAndResets() {
        BodyState s = withGland(0L, 0L);
        ProcedureResult early = ENGINE.validate(s, OWNER,
                plan(new ProcedureStep.Extract(new InstanceRef.ById(GL), "seed")), false, clock(10_000L, 299L));
        assertEquals(List.of(ProcedureEngine.MATURATION_NOT_READY), early.errorCodes());

        ProcedureResult ready = ENGINE.commit(s, OWNER,
                plan(new ProcedureStep.Extract(new InstanceRef.ById(GL), "seed")), false, clock(10_000L, 300L));
        assertTrue(ready.ok(), ready.messages().toString());
        assertEquals(List.of(new ItemPayload.Implant(SEED, Optional.empty())), ready.emitted());
        assertEquals(new MaturationRecord(10_000L, 300L, 0L, 0), ready.state().implants().get(GL).maturation().get("seed"));

        ProcedureResult notExtractable = ENGINE.validate(s, OWNER,
                plan(new ProcedureStep.Extract(new InstanceRef.ById(GL), "plain")), false, clock(0L, 0L));
        assertEquals(List.of(ProcedureEngine.MATURATION_NOT_EXTRACTABLE), notExtractable.errorCodes());
    }

    @Test
    void resetMaturationResetsAndUnknownCountersAreErrors() {
        BodyState s = withGland(0L, 0L);
        ProcedureResult reset = ENGINE.commit(s, OWNER,
                plan(new ProcedureStep.ResetMaturation(new InstanceRef.BySlot(A), "seed")), false, clock(500L, 250L));
        assertTrue(reset.ok(), reset.messages().toString());
        assertEquals(new MaturationRecord(500L, 250L, 0L, 0), reset.state().implants().get(GL).maturation().get("seed"));
        ProcedureResult unknown = ENGINE.validate(s, OWNER,
                plan(new ProcedureStep.ResetMaturation(new InstanceRef.ById(GL), "nope")), false, clock(0L, 0L));
        assertEquals(List.of(ProcedureEngine.UNKNOWN_MATURATION_COUNTER), unknown.errorCodes());
    }

    @Test
    void cooldownConditionsSeeTheProcedureClock() {
        BodyState s = withGland(0L, 1000L);
        UUID seed = UUID.randomUUID();
        assertEquals(List.of(ProcedureEngine.CONDITION_FAILED),
                ENGINE.validate(s, OWNER, plan(add(SEED, B, seed)), false, clock(0L, 1099L)).errorCodes());
        assertTrue(ENGINE.validate(s, OWNER, plan(add(SEED, B, seed)), false, clock(0L, 1100L)).ok());
    }

    @Test
    void overflowWarnsAndRemovalCheckpointsPools() {
        ProcedureResult both = ENGINE.commit(withGland(0L, 0L), OWNER, plan(add(BATTERY, B, BAT)), false, clock(5L, 5L));
        assertTrue(both.ok());
        assertTrue(both.messages().stream().anyMatch(m -> m.code().equals(ProcedureEngine.RESOURCE_OVERFLOW)
                && m.args().get(0).equals(CAPACITY.toString())), both.messages().toString());

        ProcedureResult removed = ENGINE.commit(both.state(), OWNER,
                plan(new ProcedureStep.RemoveExtension(new InstanceRef.ById(BAT))), false, clock(50L, 50L));
        assertTrue(removed.ok());
        assertEquals(new PoolResourceRecord(10.0, 5L), both.state().resources().get(ENERGY),
                "pool materialized at base max before the battery; installing a battery does not fill it");
        assertEquals(new PoolResourceRecord(10.0, 50L), removed.state().resources().get(ENERGY),
                "pool checkpointed at the procedure time before rates change");
        assertFalse(removed.messages().stream().anyMatch(m -> m.code().equals(ProcedureEngine.RESOURCE_OVERFLOW)));
    }
}
