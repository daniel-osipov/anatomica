package io.github.danielosipov.anatomica.core.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class InactiveDiffTest {
    private static final AnatomicaId EMP = AnatomicaId.of("ex", "emp");
    private static final UUID A = new UUID(0L, 10L);

    private static BodyState eye(Map<AnatomicaId, Long> reasons) {
        return BodyState.empty().withImplants(Map.of(A, ImplantInstanceRecord.builder(A, AnatomicaId.of("ex", "eye"),
                ImplantKind.EXTENSION, "anatomica:torso#a").inactiveReasons(reasons).build()));
    }

    private static List<Optional<AnatomicaId>> diff(BodyState before, BodyState after) {
        return InactiveDiff.between(before, after).stream().map(InactiveDiff.Change::reason).toList();
    }

    @Test
    void onlyTheFirstReasonAndTheLastRemovalAreReported() {
        BodyState active = eye(Map.of());
        BodyState emp = eye(Map.of(EMP, 0L));
        BodyState both = eye(Map.of(EMP, 0L, CoreIds.DISABLED_REASON, 5L));
        assertEquals(List.of(Optional.of(EMP)), diff(active, emp));
        assertEquals(List.of(), diff(emp, both));
        assertEquals(List.of(), diff(both, emp));
        assertEquals(List.of(Optional.empty()), diff(emp, active));
    }

    @Test
    void aPowerOutageIsNamedAsSuch() {
        assertEquals(List.of(Optional.of(CoreIds.UNPOWERED_REASON)),
                diff(eye(Map.of()), eye(Map.of(EMP, 0L, CoreIds.UNPOWERED_REASON, 0L))));
    }

    @Test
    void installingAndRemovingIsNoOutage() {
        assertEquals(List.of(), diff(BodyState.empty(), eye(Map.of(EMP, 0L))));
        assertEquals(List.of(), diff(eye(Map.of(EMP, 0L)), BodyState.empty()));
    }
}
