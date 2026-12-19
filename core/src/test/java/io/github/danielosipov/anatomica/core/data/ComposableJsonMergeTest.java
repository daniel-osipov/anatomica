package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class ComposableJsonMergeTest {

    @Test
    void recursiveObjectMergeComposesDistinctKeysWithoutClobbering() {
        JsonObject base = parse("""
                {
                  "parts": {
                    "anatomica:torso": {
                      "slots": {
                        "base_organ": { "category": "anatomica:any" }
                      }
                    }
                  }
                }""");
        JsonObject patch1 = parse("""
                {
                  "parts": {
                    "anatomica:torso": {
                      "slots": {
                        "marine_slot": { "category": "spacemarine:organ" }
                      }
                    }
                  }
                }""");
        JsonObject patch2 = parse("""
                {
                  "parts": {
                    "anatomica:torso": {
                      "slots": {
                        "cyber_slot": { "category": "cybermod:core" }
                      }
                    }
                  }
                }""");

        JsonObject merged = ComposableJsonMerge.merge(ComposableJsonMerge.merge(base, patch1), patch2);
        JsonObject slots = merged.getAsJsonObject("parts")
                .getAsJsonObject("anatomica:torso")
                .getAsJsonObject("slots");

        assertEquals(3, slots.size());
        assertTrue(slots.has("base_organ"));
        assertTrue(slots.has("marine_slot"));
        assertTrue(slots.has("cyber_slot"));
    }

    @Test
    void nullValueDeletesExistingKey() {
        JsonObject base = parse("""
                { "a": 1, "b": { "x": 10, "y": 20 } }""");
        JsonObject patch = parse("""
                { "a": null, "b": { "x": null } }""");

        JsonObject merged = ComposableJsonMerge.merge(base, patch);

        assertFalse(merged.has("a"));
        assertFalse(merged.getAsJsonObject("b").has("x"));
        assertEquals(20, merged.getAsJsonObject("b").get("y").getAsInt());
    }

    @Test
    void plainArrayReplacesExistingArray() {
        JsonObject base = parse("""
                { "tags": ["biological", "organic"] }""");
        JsonObject patch = parse("""
                { "tags": ["mechanical"] }""");

        JsonObject merged = ComposableJsonMerge.merge(base, patch);
        JsonArray tags = merged.getAsJsonArray("tags");

        assertEquals(1, tags.size());
        assertEquals("mechanical", tags.get(0).getAsString());
    }

    @Test
    void explicitListOpsAddRemoveAndReplaceWorkAndDeduplicate() {
        JsonObject base = parse("""
                { "tags": ["a", "b"], "replaces": ["x"] }""");
        JsonObject patch = parse("""
                {
                  "tags": { "$remove": ["a"], "$add": ["b", "c"] },
                  "replaces": { "$replace": ["y", "z"] }
                }""");

        JsonObject merged = ComposableJsonMerge.merge(base, patch);

        JsonArray tags = merged.getAsJsonArray("tags");
        assertEquals(2, tags.size());
        assertEquals("b", tags.get(0).getAsString());
        assertEquals("c", tags.get(1).getAsString());

        JsonArray replaces = merged.getAsJsonArray("replaces");
        assertEquals(2, replaces.size());
        assertEquals("y", replaces.get(0).getAsString());
        assertEquals("z", replaces.get(1).getAsString());
    }

    @Test
    void mergeDoesNotMutateInputs() {
        JsonObject base = parse("""
                { "tags": ["a"], "nested": { "k": 1 } }""");
        JsonObject patch = parse("""
                { "tags": { "$add": ["b"] }, "nested": { "m": 2 } }""");

        ComposableJsonMerge.merge(base, patch);

        assertEquals(1, base.getAsJsonArray("tags").size());
        assertFalse(base.getAsJsonObject("nested").has("m"));
        assertTrue(patch.getAsJsonObject("tags").has("$add"));
    }

    @Test
    void listPatchOnMissingBaseKeyAppliesAgainstEmptyArray() {
        JsonObject base = parse("{}");
        JsonObject patch = parse("""
                {
                  "tags": { "$add": ["biological"] },
                  "replaces": { "$remove": ["unused"] }
                }""");

        JsonObject merged = ComposableJsonMerge.merge(base, patch);

        assertTrue(merged.get("tags").isJsonArray());
        assertEquals(1, merged.getAsJsonArray("tags").size());
        assertEquals("biological", merged.getAsJsonArray("tags").get(0).getAsString());
        assertTrue(merged.get("replaces").isJsonArray());
        assertEquals(0, merged.getAsJsonArray("replaces").size());
    }

    @Test
    void malformedListPatchDirectiveThrowsIllegalArgumentException() {
        JsonObject baseWithTags = parse("""
                { "tags": ["a"], "width": 50 }""");

        assertThrows(IllegalArgumentException.class, () ->
                ComposableJsonMerge.merge(baseWithTags, parse("""
                        { "tags": { "$add": "not_an_array" } }""")));
        assertThrows(IllegalArgumentException.class, () ->
                ComposableJsonMerge.merge(baseWithTags, parse("""
                        { "tags": { "$add": ["b"], "$remov": ["a"] } }""")));
        assertThrows(IllegalArgumentException.class, () ->
                ComposableJsonMerge.merge(baseWithTags, parse("""
                        { "tags": { "$replace": ["x"], "$add": ["y"] } }""")));
        assertThrows(IllegalArgumentException.class, () ->
                ComposableJsonMerge.merge(baseWithTags, parse("""
                        { "width": { "$add": [1] } }""")));
    }

    @Test
    void nullKeysInsideNewlyAddedNestedObjectAreStripped() {
        JsonObject base = parse("{}");
        JsonObject patch = parse("""
                { "nested": { "removed": null, "kept": 1 } }""");

        JsonObject merged = ComposableJsonMerge.merge(base, patch);
        JsonObject nested = merged.getAsJsonObject("nested");

        assertFalse(nested.has("removed"));
        assertEquals(1, nested.get("kept").getAsInt());
    }

    @Test
    void nullInputsThrowNullPointerException() {
        JsonObject empty = parse("{}");
        assertThrows(NullPointerException.class, () -> ComposableJsonMerge.merge(null, empty));
        assertThrows(NullPointerException.class, () -> ComposableJsonMerge.merge(empty, null));
    }

    private static JsonObject parse(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }
}
