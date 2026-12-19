package io.github.danielosipov.anatomica.core.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import io.github.danielosipov.anatomica.core.effect.EffectSet;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.runtime.InactiveMath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ResourceMathTest {
    static final AnatomicaId CAPACITY = AnatomicaId.of("ex", "capacity");
    static final AnatomicaId ENERGY = AnatomicaId.of("ex", "energy");
    static final AnatomicaId BLADE = AnatomicaId.of("ex", "blade");
    static final AnatomicaId STABILIZER = AnatomicaId.of("ex", "stabilizer");
    static final AnatomicaId BATTERY = AnatomicaId.of("ex", "battery");
    static final AnatomicaId CHIP = AnatomicaId.of("ex", "chip");
    static final UUID B1 = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    static final UUID B2 = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    static final UUID S = UUID.fromString("00000000-0000-0000-0000-00000000005a");
    static final UUID BAT = UUID.fromString("00000000-0000-0000-0000-0000000000ba");
    static final UUID CH = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

    static final ResourceDefinition.Allocation CAP_DEF = new ResourceDefinition.Allocation(CAPACITY, 4.0, List.of(
            new ResourceDefinition.OverflowTier("strain", 0.0, EffectSet.EMPTY),
            new ResourceDefinition.OverflowTier("psychosis", 3.0, EffectSet.EMPTY)));
    static final ResourceDefinition.Pool ENERGY_DEF = new ResourceDefinition.Pool(ENERGY, 10.0, 0.0, OptionalDouble.empty());

    static final AnatomicaDataPack PACK = AnatomicaDataPack.builtInDefault().with(DatapackSections.IMPLANTS, implants())
            .with(DatapackSections.RESOURCES, Map.of(ENERGY, ENERGY_DEF, CAPACITY, CAP_DEF));

    static Map<AnatomicaId, ImplantDefinition> implants() {
        Map<AnatomicaId, ImplantDefinition> out = new LinkedHashMap<>();
        out.put(BLADE, def(BLADE, Map.of(CAPACITY, new ImplantResourceUse(3.0, 0.0, 0.0, 0.0))));
        out.put(STABILIZER, def(STABILIZER, Map.of(CAPACITY, new ImplantResourceUse(0.0, 4.0, 0.0, 0.0))));
        out.put(BATTERY, def(BATTERY, Map.of(ENERGY, new ImplantResourceUse(0.0, 10.0, 0.0, 0.5))));
        out.put(CHIP, def(CHIP, Map.of(ENERGY, new ImplantResourceUse(0.0, 0.0, 1.5, 0.0))));
        return out;
    }

    static ImplantDefinition def(AnatomicaId id, Map<AnatomicaId, ImplantResourceUse> uses) {
        return ImplantDefinition.builder(id, ImplantKind.EXTENSION).resourceUses(uses).build();
    }

    static ImplantInstanceRecord inst(UUID id, AnatomicaId implant, String slot) {
        return new ImplantInstanceRecord(id, implant, ImplantKind.EXTENSION, "part:anatomica:torso/slot:" + slot,
                Optional.empty(), 0L, 0L, 0L, 0.0, Map.of());
    }

    static ResourceContext ctx(BodyState state) {
        // Every torso slot letter used below exists in no schema; attach by treating all instances as attached.
        return new ResourceContext(PACK, state, state.implants().keySet(), ResourceEnvironment.NONE);
    }

    static BodyState body(ImplantInstanceRecord... instances) {
        Map<UUID, ImplantInstanceRecord> map = new LinkedHashMap<>();
        for (ImplantInstanceRecord i : instances) {
            map.put(i.instanceId(), i);
        }
        return BodyState.empty().withImplants(map);
    }

    @Test
    void allocationCountsDisabledCostButNotDisabledMaxBonus() {
        BodyState two = body(inst(B1, BLADE, "a"), inst(B2, BLADE, "b"), inst(S, STABILIZER, "c"));
        ResourceMath.AllocationStatus ok = ResourceMath.allocation(CAP_DEF, ctx(two));
        assertEquals(6.0, ok.used());
        assertEquals(8.0, ok.max());
        assertEquals(Optional.empty(), ok.tier());

        BodyState disabledStabilizer = InactiveMath.disable(two, S, 0L, 100L);
        ResourceMath.AllocationStatus over = ResourceMath.allocation(CAP_DEF, ctx(disabledStabilizer));
        assertEquals(6.0, over.used(), "disabled hardware still occupies allocation");
        assertEquals(4.0, over.max(), "disabled implant grants no max bonus");
        assertEquals(Optional.of("strain"), over.tier());

        BodyState disabledBlade = InactiveMath.disable(disabledStabilizer, B1, 0L, 100L);
        assertEquals(6.0, ResourceMath.allocation(CAP_DEF, ctx(disabledBlade)).used());
        BodyState psych = body(inst(B1, BLADE, "a"), inst(B2, BLADE, "b"), inst(UUID.randomUUID(), BLADE, "d"));
        assertEquals(Optional.of("psychosis"), ResourceMath.allocation(CAP_DEF, ctx(psych)).tier(), "9-4=5 > 3");
    }

    @Test
    void poolResolvesLazilyAndDepletionFiresOnceOnCrossing() {
        BodyState state = body(inst(BAT, BATTERY, "a"), inst(CH, CHIP, "b"));
        ResourceContext c = ctx(state);
        // max 20, net rate 0.5 - 1.5 = -1.0 per tick; missing record starts at max
        ResourceMath.PoolStatus fresh = ResourceMath.pool(ENERGY_DEF, c, 100L);
        assertEquals(20.0, fresh.current());
        assertEquals(20.0, fresh.max());
        assertEquals(-1.0, fresh.netRatePerTick());

        ResourceMath.Mutation first = ResourceMath.checkpoint(c, 100L);
        assertEquals(new PoolResourceRecord(20.0, 100L), first.state().resources().get(ENERGY));
        assertEquals(List.of(), first.depleted());

        ResourceMath.Mutation mid = ResourceMath.checkpoint(ctx(first.state()), 110L);
        assertEquals(10.0, mid.state().resources().get(ENERGY).current(), 1e-9);
        ResourceMath.Mutation empty = ResourceMath.checkpoint(ctx(mid.state()), 500L);
        assertEquals(0.0, empty.state().resources().get(ENERGY).current());
        assertEquals(List.of(ENERGY), empty.depleted());
        ResourceMath.Mutation again = ResourceMath.checkpoint(ctx(empty.state()), 600L);
        assertEquals(List.of(), again.depleted(), "exactly once");
    }

    @Test
    void disabledImplantStopsDrainAndRegen() {
        BodyState state = InactiveMath.disable(body(inst(BAT, BATTERY, "a"), inst(CH, CHIP, "b")), CH, 0L, 1000L);
        ResourceMath.PoolStatus status = ResourceMath.pool(ENERGY_DEF, ctx(state), 0L);
        assertEquals(0.5, status.netRatePerTick());
        BodyState noBattery = InactiveMath.disable(state, BAT, 0L, 1000L);
        ResourceMath.PoolStatus none = ResourceMath.pool(ENERGY_DEF, ctx(noBattery), 0L);
        assertEquals(10.0, none.max(), "disabled battery grants no max bonus");
        assertEquals(0.0, none.netRatePerTick());
    }

    @Test
    void spendAddAndSetClampAndReportDepletion() {
        BodyState state = body(inst(BAT, BATTERY, "a"));
        assertTrue(ResourceMath.trySpend(ctx(state), Map.of(ENERGY, 25.0), 0L).isEmpty(), "insufficient");
        ResourceMath.Mutation spent = ResourceMath.trySpend(ctx(state), Map.of(ENERGY, 15.0), 0L).orElseThrow();
        assertEquals(5.0, spent.state().resources().get(ENERGY).current());
        assertEquals(20.0, ResourceMath.add(ctx(spent.state()), ENERGY, 100.0, 0L).state().resources().get(ENERGY).current());
        assertEquals(3.0, ResourceMath.set(ctx(state), ENERGY, 3.0, 0L).state().resources().get(ENERGY).current());
        assertEquals(0.0, ResourceMath.set(ctx(state), ENERGY, -3.0, 0L).state().resources().get(ENERGY).current());
    }

    @Test
    void nonFiniteOrNegativeInputIsRejected() {
        BodyState state = body(inst(BAT, BATTERY, "a"));
        for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1.0}) {
            assertThrows(IllegalArgumentException.class,
                    () -> ResourceMath.trySpend(ctx(state), Map.of(ENERGY, bad), 0L), "cost " + bad);
        }
        for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> ResourceMath.set(ctx(state), ENERGY, bad, 0L));
            assertThrows(IllegalArgumentException.class, () -> ResourceMath.add(ctx(state), ENERGY, bad, 0L));
        }
    }

    @Test
    void aPoolSnapshotAdvancedOnTheClientMatchesTheServerValue() {
        // a materialized pool, net -1.0 per tick from 20 at 0: a snapshot at 100 advanced to 105 and to 200 equals the
        // server's own reading
        ResourceContext c = ctx(body(inst(BAT, BATTERY, "a"), inst(CH, CHIP, "b"))
                .withResources(Map.of(ENERGY, new PoolResourceRecord(20.0, 90L))));
        ResourceMath.PoolStatus snapshot = ResourceMath.pool(ENERGY_DEF, c, 100L);
        assertEquals(ResourceMath.pool(ENERGY_DEF, c, 105L), ResourceMath.advance(snapshot, 5L));
        assertEquals(ResourceMath.pool(ENERGY_DEF, c, 200L), ResourceMath.advance(snapshot, 100L), "clamped at 0");
        assertEquals(snapshot, ResourceMath.advance(snapshot, -5L), "a clock behind the snapshot does not rewind it");
    }
}
