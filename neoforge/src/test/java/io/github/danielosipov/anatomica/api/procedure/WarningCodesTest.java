package io.github.danielosipov.anatomica.api.procedure;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.danielosipov.anatomica.core.procedure.ProcedureEngine;
import org.junit.jupiter.api.Test;

class WarningCodesTest {
    /** The API cannot see the core, so both name the codes. */
    @Test
    void areTheCodesOfTheEngine() {
        assertEquals(ProcedureEngine.FATAL, WarningCodes.FATAL);
        assertEquals(ProcedureEngine.FUNCTION_LOST, WarningCodes.FUNCTION_LOST);
        assertEquals(ProcedureEngine.CASCADE_REMOVAL, WarningCodes.CASCADE_REMOVAL);
        assertEquals(ProcedureEngine.RESOURCE_OVERFLOW, WarningCodes.RESOURCE_OVERFLOW);
    }
}
