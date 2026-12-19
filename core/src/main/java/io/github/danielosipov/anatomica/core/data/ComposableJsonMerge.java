package io.github.danielosipov.anatomica.core.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Composable JSON deep-merge for {@code *_patches/} data files (Spec 14.5).
 *
 * <ul>
 *   <li>Objects merge recursively by key; {@code null} removes an existing key (and is stripped from
 *       newly inserted objects).</li>
 *   <li>Plain arrays replace the target array.</li>
 *   <li>Objects containing list-patch directives ({@code $replace}, {@code $remove}, {@code $add})
 *       update arrays composably without clobbering entries added by other mods.</li>
 * </ul>
 */
public final class ComposableJsonMerge {
    private static final String OP_REPLACE = "$replace";
    private static final String OP_REMOVE = "$remove";
    static final String OP_ADD = "$add";
    private static final Set<String> LIST_OPS = Set.of(OP_REPLACE, OP_REMOVE, OP_ADD);

    private ComposableJsonMerge() {}

    /**
     * Merges {@code patch} onto a deep copy of {@code base} without mutating either input.
     *
     * @throws NullPointerException if {@code base} or {@code patch} is null
     * @throws IllegalArgumentException if a list-patch directive is malformed or targets a non-array
     */
    public static JsonObject merge(JsonObject base, JsonObject patch) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(patch, "patch");

        JsonObject result = base.deepCopy();
        for (Map.Entry<String, JsonElement> entry : patch.entrySet()) {
            String key = entry.getKey();
            JsonElement patchValue = entry.getValue();
            if (patchValue.isJsonNull()) {
                result.remove(key);
                continue;
            }
            JsonElement existing = result.get(key);
            if (isListPatchObject(patchValue)) {
                JsonArray target = resolveListTarget(key, existing);
                result.add(key, applyListPatch(key, target, patchValue.getAsJsonObject()));
            } else if (patchValue.isJsonObject()) {
                JsonObject baseObj = (existing != null && existing.isJsonObject())
                        ? existing.getAsJsonObject()
                        : new JsonObject();
                result.add(key, merge(baseObj, patchValue.getAsJsonObject()));
            } else {
                result.add(key, patchValue.deepCopy());
            }
        }
        return result;
    }

    /** The patch that {@link #merge merges} {@code base} into {@code target}; changed lists are given in full. */
    static JsonObject diff(JsonObject base, JsonObject target) {
        JsonObject patch = new JsonObject();
        for (String key : base.keySet()) {
            if (!target.has(key)) {
                patch.add(key, JsonNull.INSTANCE);
            }
        }
        for (Map.Entry<String, JsonElement> entry : target.entrySet()) {
            JsonElement from = base.get(entry.getKey());
            JsonElement to = entry.getValue();
            if (from instanceof JsonObject fromObj && to instanceof JsonObject toObj) {
                if (!fromObj.equals(toObj)) {
                    patch.add(entry.getKey(), diff(fromObj, toObj));
                }
            } else if (!to.equals(from)) {
                patch.add(entry.getKey(), to.deepCopy());
            }
        }
        return patch;
    }

    private static boolean isListPatchObject(JsonElement element) {
        if (!element.isJsonObject()) {
            return false;
        }
        JsonObject obj = element.getAsJsonObject();
        for (String op : LIST_OPS) {
            if (obj.has(op)) {
                return true;
            }
        }
        return false;
    }

    private static JsonArray resolveListTarget(String key, JsonElement existing) {
        if (existing == null || existing.isJsonNull()) {
            return new JsonArray();
        }
        if (!existing.isJsonArray()) {
            throw new IllegalArgumentException(
                    "Cannot apply list patch directive to non-array field '" + key + "'");
        }
        return existing.getAsJsonArray();
    }

    private static JsonArray applyListPatch(String key, JsonArray existing, JsonObject ops) {
        for (Map.Entry<String, JsonElement> entry : ops.entrySet()) {
            String op = entry.getKey();
            if (!LIST_OPS.contains(op)) {
                throw new IllegalArgumentException(
                        "Unknown key '" + op + "' in list patch object for '" + key + "'");
            }
            if (!entry.getValue().isJsonArray()) {
                throw new IllegalArgumentException(
                        "List patch directive '" + op + "' for '" + key + "' must be a JSON array");
            }
        }
        if (ops.has(OP_REPLACE) && (ops.has(OP_ADD) || ops.has(OP_REMOVE))) {
            throw new IllegalArgumentException(
                    "List patch for '" + key + "' cannot combine '$replace' with '$add' or '$remove'");
        }
        if (ops.has(OP_REPLACE)) {
            return ops.getAsJsonArray(OP_REPLACE).deepCopy();
        }
        JsonArray result = existing.deepCopy();
        if (ops.has(OP_REMOVE)) {
            for (JsonElement toRemove : ops.getAsJsonArray(OP_REMOVE)) {
                removeAllMatching(result, toRemove);
            }
        }
        if (ops.has(OP_ADD)) {
            for (JsonElement toAdd : ops.getAsJsonArray(OP_ADD)) {
                if (!containsElement(result, toAdd)) {
                    result.add(toAdd.deepCopy());
                }
            }
        }
        return result;
    }

    private static void removeAllMatching(JsonArray array, JsonElement target) {
        for (int i = array.size() - 1; i >= 0; i--) {
            if (array.get(i).equals(target)) {
                array.remove(i);
            }
        }
    }

    private static boolean containsElement(JsonArray array, JsonElement target) {
        for (JsonElement element : array) {
            if (element.equals(target)) {
                return true;
            }
        }
        return false;
    }
}
