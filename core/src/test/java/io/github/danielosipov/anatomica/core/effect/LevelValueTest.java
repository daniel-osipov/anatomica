package io.github.danielosipov.anatomica.core.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import org.junit.jupiter.api.Test;

class LevelValueTest {
    private static LevelValue parse(String raw) {
        return LevelValue.parse("f.json", "x", JsonParser.parseString(raw));
    }

    @Test
    void numberIsConstant() {
        LevelValue value = parse("2.5");
        assertInstanceOf(LevelValue.Constant.class, value);
        assertEquals(2.5, value.at(1));
        assertEquals(2.5, value.at(7));
        assertTrue(value.isConstant());
    }

    @Test
    void linearFollowsVanillaSemantics() {
        LevelValue value = parse("{\"type\":\"linear\",\"base\":2,\"per_level_above_first\":0.5}");
        assertEquals(2.0, value.at(1));
        assertEquals(3.0, value.at(3));
        assertEquals(value, parse("{\"type\":\"minecraft:linear\",\"base\":2,\"per_level_above_first\":0.5}"));
    }

    @Test
    void clampedLookupFractionAndSquared() {
        assertEquals(4.0, parse("{\"type\":\"clamped\",\"value\":{\"type\":\"linear\",\"base\":1,"
                + "\"per_level_above_first\":3},\"min\":0,\"max\":4}").at(3));
        LevelValue lookup = parse("{\"type\":\"lookup\",\"values\":[1,5],\"fallback\":9}");
        assertEquals(5.0, lookup.at(2));
        assertEquals(9.0, lookup.at(3));
        assertEquals(1.5, parse("{\"type\":\"fraction\",\"numerator\":3,\"denominator\":2}").at(1));
        assertEquals(0.0, parse("{\"type\":\"fraction\",\"numerator\":3,\"denominator\":0}").at(1));
        assertEquals(10.0, parse("{\"type\":\"levels_squared\",\"added\":1}").at(3));
    }

    @Test
    void levelBelowOneCountsAsOne() {
        assertEquals(2.0, parse("{\"type\":\"linear\",\"base\":2,\"per_level_above_first\":1}").at(0));
    }

    @Test
    void rejectsBadShapes() {
        assertThrows(DataValidationException.class, () -> parse("\"x\""));
        assertThrows(DataValidationException.class, () -> parse("{\"type\":\"wavy\"}"));
        assertThrows(DataValidationException.class, () -> parse("{\"type\":\"linear\",\"base\":1}"));
        assertThrows(DataValidationException.class, () -> parse("{\"type\":\"clamped\",\"value\":1,\"min\":3,\"max\":2}"));
        assertThrows(DataValidationException.class, () -> parse("{\"type\":\"lookup\",\"values\":[],\"fallback\":1}"));
    }
}
