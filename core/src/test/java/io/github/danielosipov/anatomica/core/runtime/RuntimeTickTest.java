package io.github.danielosipov.anatomica.core.runtime;

import static io.github.danielosipov.anatomica.core.M3Fixtures.BATTERY;
import static io.github.danielosipov.anatomica.core.M3Fixtures.GLAND;
import static io.github.danielosipov.anatomica.core.M3Fixtures.clock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.M3Fixtures;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.MaturationRecord;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.SlotAddress;
import io.github.danielosipov.anatomica.core.resource.ResourceEnvironment;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RuntimeTickTest {
    static final AnatomicaDataPack PACK = M3Fixtures.pack();
    static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final UUID BAT = UUID.fromString("00000000-0000-0000-0000-0000000000ba");
    static final UUID GL = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

    static BodyState body() {
        Map<UUID, ImplantInstanceRecord> map = new LinkedHashMap<>();
        map.put(BAT, new ImplantInstanceRecord(BAT, BATTERY, ImplantKind.EXTENSION,
                new SlotAddress.PartSlot(CoreIds.TORSO, "a").toString(), Optional.empty(), 0L, 0L, 0L, 0.0, Map.of()));
        map.put(GL, new ImplantInstanceRecord(GL, GLAND, ImplantKind.EXTENSION,
                new SlotAddress.PartSlot(CoreIds.TORSO, "b").toString(), Optional.empty(), 0L, 0L, 0L, 0.0,
                Map.of("seed", new MaturationRecord(0L, 0L, 0L, 0))));
        return BodyState.empty().withImplants(map);
    }

    @Test
    void expiresDisablesReportsNewStagesOnceAndIsIdleWhenNothingChanged() {
        BodyState state = InactiveMath.disable(body(), BAT, 0L, 10L);
        RuntimeTick.Result early = RuntimeTick.run(PACK, OWNER, state, clock(5L, 5L), ResourceEnvironment.NONE);
        assertEquals(List.of(), early.power().expired());
        assertSame(state, early.state(), "nothing due: same instance, no sync needed");

        RuntimeTick.Result due = RuntimeTick.run(PACK, OWNER, state, clock(10L, 150L), ResourceEnvironment.NONE);
        assertEquals(List.of(BAT), due.power().expired().stream().map(InactiveMath.Expiry::instanceId).toList());
        assertTrue(!due.state().implants().get(BAT).disabled());
        assertEquals(List.of(new RuntimeTick.StageReached(GL, "seed", 1)), due.stages());
        assertEquals(1, due.state().implants().get(GL).maturation().get("seed").reachedStage());
        assertTrue(due.state().resources().containsKey(M3Fixtures.ENERGY), "pools checkpointed on a poll");

        RuntimeTick.Result again = RuntimeTick.run(PACK, OWNER, due.state(), clock(11L, 151L), ResourceEnvironment.NONE);
        assertEquals(List.of(), again.stages());
        assertEquals(List.of(), again.power().expired());
    }

    @Test
    void aDisableThatExpiredWhileOfflineOnlyPausesItsRatesUntilTheExpiry() {
        UUID charger = UUID.fromString("00000000-0000-0000-0000-0000000000c4");
        BodyState state = BodyState.empty()
                .withImplants(Map.of(charger, new ImplantInstanceRecord(charger, M3Fixtures.CHARGER, ImplantKind.EXTENSION,
                        new SlotAddress.PartSlot(CoreIds.TORSO, "a").toString(), Optional.empty(), 0L, 0L, 0L, 0.0,
                        Map.of())))
                .withResources(Map.of(M3Fixtures.ENERGY, new PoolResourceRecord(0.0, 0L)));
        state = InactiveMath.disable(state, charger, 0L, 20L);

        // Logged out at 0, back at 60: the charger was off for 20 ticks and regenerated 0.1/tick for the other 40.
        RuntimeTick.Result login = RuntimeTick.run(PACK, OWNER, state, clock(60L, 0L), ResourceEnvironment.NONE);

        assertEquals(List.of(charger), login.power().expired().stream().map(InactiveMath.Expiry::instanceId).toList());
        assertEquals(4.0, login.state().resources().get(M3Fixtures.ENERGY).current(), 1e-9);
    }
}
