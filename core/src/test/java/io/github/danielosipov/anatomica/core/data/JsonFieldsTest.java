package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.time.ClockKind;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class JsonFieldsTest {
    private static JsonFields fields(String json) {
        return JsonFields.of("f.json", JsonParser.parseString(json).getAsJsonObject());
    }

    private static void rejects(String field, Executable read) {
        DataValidationException ex = assertThrows(DataValidationException.class, read);
        assertEquals("f.json", ex.sourceFile());
        assertEquals(field, ex.field(), ex.getMessage());
    }

    @Test
    void absentAndNullFieldsAreTheSame() {
        for (String json : List.of("{}", "{\"k\":null}")) {
            JsonFields f = fields(json);
            assertFalse(f.has("k"));
            assertEquals(2.5, f.number("k", 2.5));
            assertEquals("x", f.string("k", "x"));
            assertTrue(f.bool("k", true));
            assertEquals(OptionalInt.empty(), f.optionalInteger("k"));
            assertEquals(Optional.empty(), f.optionalId("k"));
            assertEquals(Set.of(), f.idSet("k"));
            assertEquals(List.of(), f.idOrTagList("k", false));
            assertTrue(f.objects("k").isEmpty());
            assertTrue(f.objectList("k").isEmpty());
            rejects("k", () -> f.number("k"));
            rejects("k", () -> f.string("k"));
            rejects("k", () -> f.bool("k"));
            rejects("k", () -> f.object("k"));
            rejects("k", () -> f.id("k"));
            rejects("k", () -> f.integer("k", 0, 9));
            rejects("k", () -> f.stringList("k"));
            rejects("k", () -> f.idOrTagList("k", true));
        }
    }

    @Test
    void wrongTypesAreErrorsEvenWithAFallback() {
        JsonFields f = fields("{\"text\":\"a\",\"num\":1,\"arr\":[1]}");
        rejects("text", () -> f.number("text", 1.0));
        rejects("num", () -> f.string("num", "x"));
        rejects("num", () -> f.bool("num", true));
        rejects("num", () -> f.objects("num"));
        rejects("num", () -> f.objectList("num"));
        rejects("arr[0]", () -> f.objectList("arr"));
        rejects("arr[0]", () -> f.idSet("arr"));
    }

    @Test
    void integersAreNeverTruncated() {
        rejects("k", () -> fields("{\"k\":1.7}").optionalInteger("k"));
        rejects("k", () -> fields("{\"k\":1.7}").integer("k", 0, 9));
        rejects("k", () -> fields("{\"k\":3000000000}").optionalInteger("k"));
        rejects("k", () -> fields("{\"k\":10}").integer("k", 0, 9));
        rejects("k", () -> fields("{\"k\":0}").positiveLong("k"));
        rejects("k", () -> fields("{\"k\":1.5}").positiveLong("k"));
        assertEquals(OptionalInt.of(2), fields("{\"k\":2.0}").optionalInteger("k"));
        assertEquals(3000000000L, fields("{\"k\":3000000000}").positiveLong("k"));
    }

    @Test
    void numbersAreFiniteAndInRange() {
        rejects("k", () -> fields("{\"k\":1e999}").number("k"));
        rejects("k", () -> fields("{\"k\":-0.1}").nonNegative("k"));
        rejects("k", () -> fields("{\"k\":0}").positive("k"));
        rejects("k", () -> fields("{\"k\":1.1}").fraction("k"));
        assertEquals(0.0, fields("{\"k\":0}").fraction("k"));
        rejects("k", () -> fields("{\"k\":[1,2]}").vec3("k"));
        rejects("k[1]", () -> fields("{\"k\":[1,\"a\",2]}").vec3("k"));
    }

    @Test
    void nestedReadersNameTheWholePath() {
        JsonFields f = fields("{\"a\":{\"x\":{\"list\":[{},{\"id\":\"Bad Id\"}]}}}");
        JsonFields x = f.objects("a").get("x");
        assertEquals("a.x", x.path());
        rejects("a.x.list[1].id", () -> x.objectList("list").get(1).id("id"));
        rejects("a.x", () -> {
            throw x.error("whole object");
        });
    }

    @Test
    void listReadersNameTheBadElement() {
        JsonFields f = fields("{\"o\":{\"ok\":[1,2],\"low\":[1,-1],\"text\":[1,\"a\"],\"one\":[1]}}").object("o");
        assertArrayEquals(new int[] {1, 2}, f.intPair("ok", 1));
        rejects("o.low[1]", () -> f.intPair("low", 0));
        rejects("o.one", () -> f.intPair("one", 0));
        rejects("o.none", () -> f.intPair("none", 0));
        assertEquals(List.of(1L, 2L), f.positiveLongList("ok"));
        assertEquals(List.of(), f.positiveLongList("none"));
        rejects("o.low[1]", () -> f.positiveLongList("low"));
        rejects("o.text[1]", () -> f.positiveLongList("text"));
    }

    @Test
    void optionalObjectIsEmptyOnlyWhenAbsentOrNull() {
        JsonFields f = fields("{\"o\":{\"k\":{}},\"nil\":null,\"num\":1}");
        assertEquals(Optional.of("o"), f.optionalObject("o").map(JsonFields::path));
        assertEquals(Optional.empty(), f.optionalObject("nil"));
        assertEquals(Optional.empty(), f.optionalObject("none"));
        rejects("num", () -> f.optionalObject("num"));
    }

    @Test
    void checkWithoutAKeyBlamesTheWholeObject() {
        JsonFields o = fields("{\"o\":{}}").object("o");
        rejects("o", () -> o.check(() -> {
            throw new IllegalArgumentException("bad");
        }));
    }

    @Test
    void choicesReportTheParsersOwnMessage() {
        assertEquals(ClockKind.PLAY_TIME, fields("{\"k\":\"play_time\"}").choice("k", ClockKind::fromWire));
        rejects("k", () -> fields("{\"k\":\"lunch_time\"}").choice("k", ClockKind::fromWire));
        assertEquals(ClockKind.WORLD_TIME, fields("{}").choice("k", ClockKind.WORLD_TIME, ClockKind::fromWire));
    }

    @Test
    void idsAndTagsAreValidatedAndKeptAsWritten() {
        JsonFields f = fields("{\"one\":\"#ex:a\",\"many\":[\"ex:b\",\"#ex:c\"],\"bad\":[\"ex:b\",\"#No\"],\"none\":[]}");
        assertEquals(List.of("#ex:a"), f.idOrTagList("one", true));
        assertEquals(List.of("ex:b", "#ex:c"), f.idOrTagList("many", true));
        rejects("bad[1]", () -> f.idOrTagList("bad", false));
        rejects("none", () -> f.idOrTagList("none", true));
        assertEquals(AnatomicaId.parse("ex:b"), fields("{\"k\":\"ex:b\"}").id("k"));
    }

    @Test
    void newerSchemaVersionsAreRejected() {
        fields("{}").requireSchemaVersion(1);
        fields("{\"schema_version\":1}").requireSchemaVersion(1);
        rejects("schema_version", () -> fields("{\"schema_version\":2}").requireSchemaVersion(1));
    }

    @Test
    void longsAreExactAtTheEdgesOfADouble() {
        for (String raw : List.of("9223372036854775808", "0.99999999999999999999")) {
            JsonFields f = JsonFields.of("f.json",
                    JsonParser.parseString("{\"t\":" + raw + "}").getAsJsonObject());
            assertThrows(DataValidationException.class, () -> f.positiveLong("t"), raw);
            assertThrows(DataValidationException.class, () -> f.positiveInt("t"), raw);
        }
        JsonFields max = JsonFields.of("f.json",
                JsonParser.parseString("{\"t\":9223372036854775807,\"e\":1e3}").getAsJsonObject());
        assertEquals(Long.MAX_VALUE, max.positiveLong("t"));
        assertEquals(1000L, max.positiveLong("e"));
    }
}
