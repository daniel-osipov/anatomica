package io.github.danielosipov.anatomica.internal.data;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import org.junit.jupiter.api.Test;

/** Loaders skip one file on a {@link DataValidationException} only; anything else would abort the whole reload. */
class TypeBridgeTest {
    private static final JsonObject WRONG_SHAPE = JsonParser.parseString("{\"tag\": {}}").getAsJsonObject();

    @Test
    void whateverAnEffectTypeThrowsNamesTheFile() {
        assertNamesTheFile(assertThrows(DataValidationException.class, () -> EffectTypeBridge.parse(json -> {
            String tag = json.get("tag").getAsString();
            return context -> tag.isEmpty();
        }, "a.json", "effects.x", WRONG_SHAPE)));
        assertNamesTheFile(assertThrows(DataValidationException.class, () -> EffectTypeBridge.parse(json -> {
            throw new JsonSyntaxException("Missing strength");
        }, "a.json", "effects.x", WRONG_SHAPE)));
    }

    @Test
    void whateverAConditionTypeThrowsNamesTheFile() {
        assertNamesTheFile(assertThrows(DataValidationException.class, () -> ConditionTypeBridge.parse(json -> {
            String tag = json.get("tag").getAsString();
            return context -> tag.isEmpty();
        }, "a.json", "effects.x", WRONG_SHAPE)));
        assertNamesTheFile(assertThrows(DataValidationException.class,
                () -> ConditionTypeBridge.parse(json -> null, "a.json", "effects.x", WRONG_SHAPE)));
    }

    private static void assertNamesTheFile(DataValidationException error) {
        assertTrue(error.getMessage().contains("a.json") && error.getMessage().contains("effects.x"), error.getMessage());
    }
}
