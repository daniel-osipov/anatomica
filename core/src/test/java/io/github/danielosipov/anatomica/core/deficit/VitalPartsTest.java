package io.github.danielosipov.anatomica.core.deficit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class VitalPartsTest {
    static final AnatomicaDataPack PACK = TestFixtures.pack();
    static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final UUID SECOND_HEART = UUID.fromString("00000000-0000-0000-0000-0000000000e1");

    static PartRecord missing(Map<AnatomicaId, String> markers) {
        return new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), markers);
    }

    static BodyState body(Map<AnatomicaId, PartRecord> parts, Map<UUID, ImplantInstanceRecord> implants) {
        return new BodyState(BodyState.FORMAT_VERSION, parts, Map.of(), implants, 0L, 0L, Map.of(), Map.of());
    }

    static Set<AnatomicaId> vitalActive(BodyState state, AnatomicaDataPack pack) {
        Set<AnatomicaId> out = new java.util.LinkedHashSet<>();
        for (AnatomicaId id : BodyEvaluator.evaluate(state, pack, OWNER).activeDeficits()) {
            if (pack.deficits().get(id).vital()) {
                out.add(id);
            }
        }
        return out;
    }

    @Test
    void vitalPartsAreHeartAndLungs() {
        assertEquals(Set.of(CoreIds.HEART, CoreIds.LUNGS), VitalParts.parts(PACK), "Spec 4.5");
    }

    @Test
    void restoresOnlyTheVitalPartsAndKeepsTheirMarkers() {
        Map<AnatomicaId, PartRecord> parts = new LinkedHashMap<>();
        parts.put(CoreIds.LEFT_ARM, missing(Map.of()));
        parts.put(CoreIds.HEART, missing(Map.of(CoreIds.PERMANENT_MARKER, "")));
        parts.put(CoreIds.LUNGS, missing(Map.of()));
        parts.put(CoreIds.LEFT_EYE, missing(Map.of(CoreIds.PERMANENT_MARKER, "")));

        BodyState restored = VitalParts.restore(body(parts, Map.of()), PACK, OWNER);

        assertEquals(CorePartState.MISSING, restored.parts().get(CoreIds.LEFT_ARM).state(), "not vital");
        assertEquals(CorePartState.MISSING, restored.parts().get(CoreIds.LEFT_EYE).state(), "not vital");
        assertEquals(new PartRecord(CorePartState.NATURAL, OriginRecord.SELF, Optional.empty(),
                Map.of(CoreIds.PERMANENT_MARKER, "")), restored.parts().get(CoreIds.HEART),
                "a slipped-through permanent marker does not keep a vital part missing, but survives");
        assertFalse(restored.parts().containsKey(CoreIds.LUNGS), "restored to the default natural part");
        assertEquals(Set.of(), vitalActive(restored, PACK));
    }

    @Test
    void aBodyWithoutVitalDeficitsIsUnchanged() {
        BodyState state = body(Map.of(CoreIds.RIGHT_LEG, missing(Map.of())), Map.of());
        assertSame(state, VitalParts.restore(state, PACK, OWNER));
    }

    @Test
    void anotherCirculationSourceMeansNoRestore() {
        Map<UUID, ImplantInstanceRecord> implants = Map.of(SECOND_HEART, new ImplantInstanceRecord(SECOND_HEART,
                TestFixtures.SECONDARY_HEART, ImplantKind.EXTENSION, "anatomica:torso#a", Optional.empty(), 0L, 0L,
                0L, 0.0, Map.of()));
        BodyState state = body(Map.of(CoreIds.HEART, missing(Map.of())), implants);
        assertSame(state, VitalParts.restore(state, PACK, OWNER));
    }

    @Test
    void anAnyRuleRestoresEveryPartItNeeds() {
        AnatomicaId rule = AnatomicaId.of("ex", "frail");
        Map<AnatomicaId, NamedJson> files = Map.of(rule, DeficitJsonLoaderTest.named("frail", """
                {"condition":{"type":"anatomica:functions_missing","match":"any",
                              "functions":["anatomica:left_hand","anatomica:right_hand"]},
                 "vital":true}"""));
        List<String> errors = new ArrayList<>();
        AnatomicaDataPack pack = PACK.with(DatapackSections.DEFICITS,
                DeficitJsonLoaderTest.load(files, List.of(), errors));
        assertEquals(List.of(), errors);
        Map<AnatomicaId, PartRecord> parts = new LinkedHashMap<>();
        parts.put(CoreIds.LEFT_ARM, missing(Map.of()));
        parts.put(CoreIds.RIGHT_ARM, missing(Map.of()));
        parts.put(CoreIds.LEFT_LEG, missing(Map.of()));

        BodyState restored = VitalParts.restore(body(parts, Map.of()), pack, OWNER);

        assertEquals(Set.of(CoreIds.LEFT_LEG), restored.parts().keySet(), "both arms back, the leg stays missing");
        assertEquals(Set.of(CoreIds.LEFT_ARM, CoreIds.RIGHT_ARM), VitalParts.parts(pack));
    }
}
