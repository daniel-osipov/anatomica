package io.github.danielosipov.anatomica.core.implant;

import com.google.gson.JsonElement;
import java.util.Objects;

/**
 * The whole source item of an installed implant, kept as opaque encoded data so {@code :core} needs no Minecraft types
 * and items of removed mods survive untouched (Spec 15.1). The platform layer encodes and decodes it.
 */
public final class StoredItem {
    private final JsonElement json;

    private StoredItem(JsonElement json) {
        this.json = json;
    }

    public static StoredItem of(JsonElement json) {
        return new StoredItem(Objects.requireNonNull(json, "json").deepCopy());
    }

    /** A copy of the encoded item. */
    public JsonElement json() {
        return json.deepCopy();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof StoredItem other && json.equals(other.json);
    }

    @Override
    public int hashCode() {
        return json.hashCode();
    }

    @Override
    public String toString() {
        return "StoredItem" + json;
    }
}
