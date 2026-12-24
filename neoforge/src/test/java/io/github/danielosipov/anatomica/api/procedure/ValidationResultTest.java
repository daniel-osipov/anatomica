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

    @Test
    void onlyAFatalWarningIsFatal() {
        ValidationResult risky = new ValidationResult(List.of(warning("test:risky")));
        ValidationResult fatal = new ValidationResult(List.of(warning("test:risky"), warning(WarningCodes.FATAL)));
        ValidationResult invalid = new ValidationResult(List.of(new ValidationMessage(ValidationMessage.Severity.ERROR,
                WarningCodes.FATAL, ValidationMessage.BODY_WIDE, List.of(), Component.empty())));
        assertEquals(List.of(false, true, false), List.of(risky.isFatal(), fatal.isFatal(), invalid.isFatal()));
        for (WarningPolicy policy : WarningPolicy.values()) {
            assertEquals(List.of(true, policy == WarningPolicy.ACCEPT_ALL, false),
                    List.of(policy.accepts(risky), policy.accepts(fatal), policy.accepts(invalid)), policy.name());
        }
    }
}
