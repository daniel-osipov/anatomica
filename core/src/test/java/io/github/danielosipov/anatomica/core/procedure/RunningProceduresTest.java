package io.github.danielosipov.anatomica.core.procedure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.procedure.RunningProcedures.Involvement;
import io.github.danielosipov.anatomica.core.procedure.RunningProcedures.Role;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RunningProceduresTest {
    private static final UUID PATIENT = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID SURGEON = UUID.fromString("00000000-0000-0000-0000-00000000000c");
    private static final UUID OP1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OP2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OP3 = UUID.fromString("00000000-0000-0000-0000-000000000003");

    @Test
    void locksThePatientUntilFinishedExactlyOnce() {
        RunningProcedures<String> running = new RunningProcedures<>();
        assertTrue(running.tryStart(OP1, PATIENT, Optional.empty(), "op1"));
        assertTrue(running.isLocked(PATIENT));
        assertFalse(running.tryStart(OP2, PATIENT, Optional.empty(), "op2"), "second procedure on a locked body");

        assertTrue(running.finish(OP1));
        assertFalse(running.finish(OP1), "finishing twice reports false");
        assertFalse(running.isLocked(PATIENT));
        assertTrue(running.tryStart(OP2, PATIENT, Optional.empty(), "op2"));
    }

    @Test
    void reportsEveryProcedureAHolderTakesPartIn() {
        RunningProcedures<String> running = new RunningProcedures<>();
        running.tryStart(OP1, PATIENT, Optional.of(SURGEON), "op1");
        running.tryStart(OP2, OTHER, Optional.of(PATIENT), "op2");
        running.tryStart(OP3, SURGEON, Optional.empty(), "op3");

        assertEquals(List.of(new Involvement<>("op1", Role.PATIENT), new Involvement<>("op2", Role.SURGEON)),
                running.involving(PATIENT));
        assertEquals(List.of(new Involvement<>("op1", Role.SURGEON), new Involvement<>("op3", Role.PATIENT)),
                running.involving(SURGEON));
        assertEquals(List.of("op1", "op2", "op3"), running.all(), "start order");
    }

    @Test
    void aSelfSurgeonIsReportedOnceAsPatient() {
        RunningProcedures<String> running = new RunningProcedures<>();
        running.tryStart(OP1, PATIENT, Optional.of(PATIENT), "op1");
        assertEquals(List.of(new Involvement<>("op1", Role.PATIENT)), running.involving(PATIENT));
    }
}
