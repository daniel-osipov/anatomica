package io.github.danielosipov.anatomica.core.corpse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CorpseTest {
    static NamedJson named(String src, String json) {
        return new NamedJson(src, JsonParser.parseString(json).getAsJsonObject());
    }

    /** Files keyed by the namespace before ':' in their source name. */
    static Map<String, NamedJson> ns(NamedJson... files) {
        Map<String, NamedJson> out = new LinkedHashMap<>();
        for (NamedJson f : files) {
            out.put(f.sourceName().substring(0, f.sourceName().indexOf(':')), f);
        }
        return out;
    }

    @Test
    void enabledIsOrMergedAndNumbersFollowPatches() {
        NamedJson library = named("anatomica:corpse.json", "{\"enabled\":false,\"max_lifetime\":72000}");
        NamedJson marine = named("marine:corpse.json", "{\"enabled\":true,\"max_lifetime\":5}");
        NamedJson other = named("other:corpse.json", "{\"enabled\":false}");
        List<String> errors = new ArrayList<>();

        CorpseConfig off = CorpseConfig.load(ns(library, other), List.of(), CorpseConfig.DISABLED, errors::add);
        assertFalse(off.enabled());
        assertEquals(72000L, off.maxLifetimeTicks());

        CorpseConfig on = CorpseConfig.load(ns(library, marine, other), List.of(), CorpseConfig.DISABLED, errors::add);
        assertTrue(on.enabled(), "any namespace enabling corpses enables them");
        assertEquals(72000L, on.maxLifetimeTicks(), "only the library file and corpse_patches set numbers");

        CorpseConfig patched = CorpseConfig.load(ns(library, marine),
                List.of(named("pack:corpse_patches/short.json", "{\"max_lifetime\":0}")), CorpseConfig.DISABLED, errors::add);
        assertEquals(0L, patched.maxLifetimeTicks(), "0 = infinite");
        assertTrue(errors.isEmpty(), errors.toString());

        CorpseConfig broken = CorpseConfig.load(ns(named("anatomica:corpse.json", "{\"max_lifetime\":-1}")),
                List.of(), on, errors::add);
        assertEquals(on, broken, "an invalid config keeps the previous one");
        assertEquals(1, errors.size());
        assertTrue(errors.getFirst().contains("max_lifetime"), errors.getFirst());
    }

    @Test
    void lifetimeAgesAtTheDecayRateAndPausesWhenCooled() {
        CorpseClock clock = CorpseClock.start(1000L);
        assertEquals(500L, clock.ageAt(1500L));
        CorpseClock cooled = clock.withRate(0.0, 1500L);
        assertEquals(500L, cooled.ageAt(90_000L), "rate 0 pauses aging");
        CorpseClock slow = cooled.withRate(0.1, 90_000L);
        assertEquals(510L, slow.ageAt(90_100L));
        assertEquals(500L, clock.ageAt(1500L), "checkpoints never rewrite the past");
        assertEquals(0L, clock.ageAt(0L), "a clock running backwards ages nothing");
        assertThrows(IllegalArgumentException.class, () -> clock.withRate(-1.0, 0L));

        assertFalse(clock.expired(0L, Long.MAX_VALUE / 2), "max_lifetime 0 is infinite");
        assertFalse(clock.expired(600L, 1500L));
        assertTrue(clock.expired(500L, 1500L));
    }

    @Test
    void despawnsWhenNothingHarvestableIsLeftOrLifetimeEnds() {
        AnatomicaDataPack pack = TestFixtures.pack();
        long organTicks = 12000L;
        BodyState natural = BodyState.empty();
        CorpseClock clock = CorpseClock.start(0L);

        assertFalse(CorpseLifecycle.shouldDespawn(natural, pack, clock, 72000L, organTicks - 1));
        assertTrue(CorpseLifecycle.shouldDespawn(natural, pack, clock, 0L, 24000L),
                "every natural part rotted (limbs last 24000 ticks)");
        assertTrue(CorpseLifecycle.shouldDespawn(natural, pack, clock, 100L, 100L), "max_lifetime reached");

        Map<io.github.danielosipov.anatomica.core.AnatomicaId, PartRecord> missing = new LinkedHashMap<>();
        for (var id : pack.schema().parts().keySet()) {
            missing.put(id, new PartRecord(CorePartState.MISSING,
                    io.github.danielosipov.anatomica.core.body.OriginRecord.SELF, Optional.empty(), Map.of()));
        }
        BodyState empty = new BodyState(BodyState.FORMAT_VERSION, missing, Map.of(), Map.of(), 0L, 0L, Map.of(),
                Map.of());
        assertTrue(CorpseLifecycle.shouldDespawn(empty, pack, clock, 0L, 1L), "harvested empty");

        UUID battery = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
        BodyState mechanical = empty.withImplants(Map.of(battery, new ImplantInstanceRecord(battery, TestFixtures.BATTERY,
                ImplantKind.EXTENSION, "anatomica:torso#a", Optional.empty(), 0L, 0L, 0L, 0.0, Map.of())));
        assertFalse(CorpseLifecycle.shouldDespawn(mechanical, pack, clock, 0L, 1_000_000L),
                "mechanical implants never rot");

        assertEquals(organTicks - 100L, CorpseLifecycle.remainingFreshness(pack,
                new io.github.danielosipov.anatomica.core.procedure.ItemPayload.NaturalPart(CoreIds.HEART,
                        io.github.danielosipov.anatomica.core.body.OriginRecord.SELF), clock, 100L).orElseThrow());
    }
}
