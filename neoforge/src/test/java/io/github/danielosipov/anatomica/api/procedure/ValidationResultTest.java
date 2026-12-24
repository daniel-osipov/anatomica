package io.github.danielosipov.anatomica.api.procedure;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.danielosipov.anatomica.api.body.Functions;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class ValidationResultTest {
    private static ValidationMessage warning(String code, String... args) {
        return new ValidationMessage(ValidationMessage.Severity.WARNING, code, ValidationMessage.BODY_WIDE, List.of(args),
                Component.literal(code));
    }

    /** {@code Validate} listeners can use any code, and their warnings have no arguments. */
    @Test
    void lostFunctionsIgnoresWarningsThatNameNone() {
        ValidationResult result = new ValidationResult(List.of(warning("function_lost"), warning("function_lost", "Not an ID"),
                warning("function_lost", Functions.RIGHT_HAND.toString())));
        assertEquals(Set.of(Functions.RIGHT_HAND), result.lostFunctions());
    }
}
