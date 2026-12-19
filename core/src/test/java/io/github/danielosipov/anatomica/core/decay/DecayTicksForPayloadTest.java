package io.github.danielosipov.anatomica.core.decay;

import io.github.danielosipov.anatomica.core.data.ModelSections;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class DecayTicksForPayloadTest {
    private final AnatomicaDataPack pack = TestFixtures.pack();

    @Test
    void naturalPartsDecayByTheirSchemaDefinition() {
        var arm = pack.schema().part(CoreIds.LEFT_ARM).orElseThrow();
        assertEquals(OptionalLong.of(pack.model(ModelSections.DECAY).ticksFor(arm)),
                pack.decayTicksFor(new ItemPayload.NaturalPart(CoreIds.LEFT_ARM, OriginRecord.SELF)));
    }

    @Test
    void onlyBiologicalImplantsDecay() {
        assertEquals(OptionalLong.of(pack.model(ModelSections.DECAY).biologicalImplantTicks()),
                pack.decayTicksFor(new ItemPayload.Implant(TestFixtures.SECONDARY_HEART, Optional.empty())));
        assertEquals(OptionalLong.empty(),
                pack.decayTicksFor(new ItemPayload.Implant(TestFixtures.BATTERY, Optional.empty())));
    }

    @Test
    void unknownPartsAndImplantsDoNotDecay() {
        AnatomicaId unknown = AnatomicaId.of("gone", "thing");
        assertEquals(OptionalLong.empty(), pack.decayTicksFor(new ItemPayload.NaturalPart(unknown, OriginRecord.SELF)));
        assertEquals(OptionalLong.empty(), pack.decayTicksFor(new ItemPayload.Implant(unknown, Optional.empty())));
    }
}
