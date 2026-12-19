package io.github.danielosipov.anatomica.core.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.DoublePredicate;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Reads the fields of one JSON object of a datapack file. Every reader returns a checked value or throws a
 * {@link DataValidationException} naming the file and the whole field path.
 *
 * <p>The same rules hold for every field: an explicit {@code null} counts as absent, an absent field is an error unless
 * the reader takes a fallback or returns an optional or empty value, and a present field of the wrong type is always an
 * error. Numbers are finite, and integers are never rounded.
 */
public final class JsonFields {
    private final String source;
    private final String path;
    private final JsonObject json;

    private JsonFields(String source, String path, JsonObject json) {
        this.source = Objects.requireNonNull(source, "source");
        this.path = Objects.requireNonNull(path, "path");
        this.json = Objects.requireNonNull(json, "json");
    }

    /** The root object of {@code source}. */
    public static JsonFields of(String source, JsonObject json) {
        return new JsonFields(source, "", json);
    }

    public static JsonFields of(NamedJson named) {
        return of(named.sourceName(), named.json());
    }

    /** {@code el} as the object at {@code path} of {@code source}; an empty path is the root. */
    public static JsonFields at(String source, String path, JsonElement el) {
        if (!(el instanceof JsonObject object)) {
            throw new DataValidationException(source, path, "Expected JSON object");
        }
        return new JsonFields(source, path, object);
    }

    /** Parses an ID that is not the value of a field, such as an object key. */
    public static AnatomicaId parseId(String source, String field, String raw) {
        try {
            return AnatomicaId.parse(raw);
        } catch (IllegalArgumentException ex) {
            throw new DataValidationException(source, field, ex.getMessage());
        }
    }

    public String source() {
        return source;
    }

    /** Path of this object in its file; empty for the root. */
    public String path() {
        return path;
    }

    /** Path of the field {@code key}. */
    public String path(String key) {
        return path.isEmpty() ? key : path + "." + key;
    }

    public JsonObject json() {
        return json;
    }

    /** An error about this whole object. */
    public DataValidationException error(String detail) {
        return new DataValidationException(source, path, detail);
    }

    /** An error about the field {@code key}. */
    public DataValidationException error(String key, String detail) {
        return new DataValidationException(source, path(key), detail);
    }

    public boolean has(String key) {
        return raw(key).isPresent();
    }

    /** The unchecked value, for fields with more than one shape. */
    public Optional<JsonElement> raw(String key) {
        return Optional.ofNullable(json.get(key)).filter(el -> !el.isJsonNull());
    }

    private JsonElement required(String key, String expected) {
        return raw(key).orElseThrow(() -> error(key, expected));
    }

    // ---- objects and lists ----

    public JsonFields object(String key) {
        return at(source, path(key), required(key, "Expected JSON object"));
    }

    /** The object {@code key}, or an empty one. */
    public JsonFields objectOrEmpty(String key) {
        return at(source, path(key), raw(key).orElseGet(JsonObject::new));
    }

    public Optional<JsonFields> optionalObject(String key) {
        return raw(key).map(el -> at(source, path(key), el));
    }

    /** The objects in the object {@code key}, by their key; none if absent. */
    public Map<String, JsonFields> objects(String key) {
        JsonFields parent = objectOrEmpty(key);
        Map<String, JsonFields> out = new LinkedHashMap<>();
        parent.json.entrySet().forEach(entry ->
                out.put(entry.getKey(), at(source, parent.path(entry.getKey()), entry.getValue())));
        return out;
    }

    /** The elements of the array {@code key}; none if absent. */
    public List<JsonElement> list(String key) {
        Optional<JsonElement> el = raw(key);
        if (el.isEmpty()) {
            return List.of();
        }
        if (!(el.get() instanceof JsonArray array)) {
            throw error(key, "Expected JSON array");
        }
        return array.asList();
    }

    /** The objects in the array {@code key}; none if absent. */
    public List<JsonFields> objectList(String key) {
        List<JsonElement> list = list(key);
        List<JsonFields> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            out.add(at(source, path(key) + "[" + i + "]", list.get(i)));
        }
        return out;
    }

    // ---- strings ----

    public String string(String key) {
        return string(key, required(key, "Expected string"));
    }

    public String string(String key, String fallback) {
        return optionalString(key).orElse(fallback);
    }

    public Optional<String> optionalString(String key) {
        return raw(key).map(el -> string(key, el));
    }

    private String string(String at, JsonElement el) {
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
            throw error(at, "Expected string");
        }
        return el.getAsString();
    }

    public List<String> stringList(String key) {
        required(key, "Expected JSON array");
        List<JsonElement> list = list(key);
        List<String> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            out.add(string(key + "[" + i + "]", list.get(i)));
        }
        return out;
    }

    /**
     * A string that {@code parser} turns into a value.
     *
     * @param parser throws {@link IllegalArgumentException} with the message to report
     */
    public <T> T choice(String key, Function<String, T> parser) {
        String raw = string(key);
        return check(key, () -> parser.apply(raw));
    }

    public <T> T choice(String key, T fallback, Function<String, T> parser) {
        return has(key) ? choice(key, parser) : fallback;
    }

    /** One of {@code values}, spelled as {@code wireName} says. */
    public <E> E choice(String key, E[] values, Function<E, String> wireName) {
        return choice(key, raw -> {
            List<String> names = new ArrayList<>();
            for (E value : values) {
                if (wireName.apply(value).equals(raw)) {
                    return value;
                }
                names.add("\"" + wireName.apply(value) + "\"");
            }
            throw new IllegalArgumentException("Unknown value '" + raw + "', expected one of " + String.join(", ", names));
        });
    }

    public <E> E choice(String key, E fallback, E[] values, Function<E, String> wireName) {
        return has(key) ? choice(key, values, wireName) : fallback;
    }

    /** One of two strings: whether it is {@code yes} rather than {@code no}. */
    public boolean either(String key, String yes, String no, boolean fallback) {
        Optional<String> raw = optionalString(key);
        if (raw.isPresent() && !raw.get().equals(yes) && !raw.get().equals(no)) {
            throw error(key, "Expected \"" + yes + "\" or \"" + no + "\"");
        }
        return raw.map(yes::equals).orElse(fallback);
    }

    /** Builds a value from already read fields; an {@link IllegalArgumentException} becomes an error at {@code key}. */
    public <T> T check(String key, Supplier<T> build) {
        try {
            return build.get();
        } catch (IllegalArgumentException ex) {
            throw error(key, ex.getMessage());
        }
    }

    /** Builds a value from already read fields; an {@link IllegalArgumentException} becomes an error about this object. */
    public <T> T check(Supplier<T> build) {
        try {
            return build.get();
        } catch (IllegalArgumentException ex) {
            throw error(ex.getMessage());
        }
    }

    // ---- booleans and numbers ----

    public boolean bool(String key) {
        JsonElement el = required(key, "Expected boolean");
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isBoolean()) {
            throw error(key, "Expected boolean");
        }
        return el.getAsBoolean();
    }

    public boolean bool(String key, boolean fallback) {
        return has(key) ? bool(key) : fallback;
    }

    public double number(String key) {
        return number(source, path(key), json.get(key));
    }

    public double number(String key, double fallback) {
        return has(key) ? number(key) : fallback;
    }

    /** A finite number that is not the value of a field, such as a list element. */
    public static double number(String source, String field, JsonElement el) {
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()
                || !Double.isFinite(el.getAsDouble())) {
            throw new DataValidationException(source, field, "Expected a finite number");
        }
        return el.getAsDouble();
    }

    public double nonNegative(String key) {
        return inRange(key, value -> value >= 0.0, "Expected a finite number >= 0");
    }

    public double nonNegative(String key, double fallback) {
        return has(key) ? nonNegative(key) : fallback;
    }

    public double positive(String key) {
        return inRange(key, value -> value > 0.0, "Expected a finite number > 0");
    }

    /** A number in {@code [0, 1]}. */
    public double fraction(String key) {
        return inRange(key, value -> value >= 0.0 && value <= 1.0, "Expected a number in [0, 1]");
    }

    public double fraction(String key, double fallback) {
        return has(key) ? fraction(key) : fallback;
    }

    /** A number in {@code (0, 1]}. */
    public double positiveFraction(String key) {
        return inRange(key, value -> value > 0.0 && value <= 1.0, "Expected a fraction in (0, 1]");
    }

    private double inRange(String key, DoublePredicate range, String expected) {
        JsonElement el = required(key, expected);
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber() || !Double.isFinite(el.getAsDouble())
                || !range.test(el.getAsDouble())) {
            throw error(key, expected + ", was " + el);
        }
        return el.getAsDouble();
    }

    /** A number that is still finite as a {@code float}. */
    public float floatNumber(String key) {
        return toFloat(key, number(key));
    }

    /** A number that is still finite and above 0 as a {@code float}. */
    public float positiveFloat(String key) {
        float value = toFloat(key, positive(key));
        if (value <= 0f) {
            throw error(key, "Expected a finite number > 0");
        }
        return value;
    }

    private float toFloat(String at, double value) {
        if (!Float.isFinite((float) value)) {
            throw error(at, "Expected a finite number");
        }
        return (float) value;
    }

    /** Three numbers that are still finite as {@code float}s. */
    public float[] floatVec3(String key) {
        double[] v = vec3(key);
        return new float[] {toFloat(key + "[0]", v[0]), toFloat(key + "[1]", v[1]), toFloat(key + "[2]", v[2])};
    }

    /** Three finite numbers. */
    public double[] vec3(String key) {
        return numbers(key, 3, "Expected [x, y, z]");
    }

    /** A list of finite numbers. */
    public double[] numbers(String key) {
        return numbers(key, -1, "Expected array of numbers");
    }

    private double[] numbers(String key, int size, String expected) {
        if (!(required(key, expected) instanceof JsonArray array) || size >= 0 && array.size() != size) {
            throw error(key, expected);
        }
        double[] out = new double[array.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = number(source, path(key) + "[" + i + "]", array.get(i));
        }
        return out;
    }

    /** A whole number in {@code [min, max]}. */
    public int integer(String key, int min, int max) {
        return integer(key, required(key, "Expected integer"), min, max);
    }

    public int integer(String key, int fallback, int min, int max) {
        return has(key) ? integer(key, min, max) : fallback;
    }

    public OptionalInt optionalInteger(String key) {
        return has(key) ? OptionalInt.of(integer(key, Integer.MIN_VALUE, Integer.MAX_VALUE)) : OptionalInt.empty();
    }

    /** Two whole numbers of at least {@code min}. */
    public int[] intPair(String key, int min) {
        List<JsonElement> list = list(key);
        if (list.size() != 2) {
            throw error(key, "Expected two integers");
        }
        return new int[] {integer(key + "[0]", list.get(0), min, Integer.MAX_VALUE),
                integer(key + "[1]", list.get(1), min, Integer.MAX_VALUE)};
    }

    private int integer(String at, JsonElement el, int min, int max) {
        OptionalLong raw = whole(number(source, path(at), el), el);
        if (raw.isEmpty() || raw.getAsLong() < min || raw.getAsLong() > max) {
            throw error(at, min == Integer.MIN_VALUE && max == Integer.MAX_VALUE
                    ? "Expected integer, was " + el
                    : "Expected integer in [" + min + ", " + max + "], was " + el);
        }
        return (int) raw.getAsLong();
    }

    /** The exact value, because a {@code double} rounds near whole numbers and above 2^53; empty if not a long. */
    private static OptionalLong whole(double finite, JsonElement el) {
        if (finite != Math.rint(finite)) {
            return OptionalLong.empty();
        }
        try {
            return OptionalLong.of(el.getAsBigDecimal().longValueExact());
        } catch (ArithmeticException | NumberFormatException ex) {
            return OptionalLong.empty();
        }
    }

    /** A whole number above 0 that fits an {@code int}. */
    public int positiveInt(String key) {
        return integer(key, 1, Integer.MAX_VALUE);
    }

    /** A whole number above 0, for example ticks. */
    public long positiveLong(String key) {
        return positiveLong(key, json.get(key));
    }

    /** An array of whole numbers above 0; empty if absent. */
    public List<Long> positiveLongList(String key) {
        List<JsonElement> list = list(key);
        List<Long> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            out.add(positiveLong(key + "[" + i + "]", list.get(i)));
        }
        return out;
    }

    private long positiveLong(String at, JsonElement el) {
        OptionalLong raw = whole(number(source, path(at), el), el);
        if (raw.isEmpty() || raw.getAsLong() <= 0L) {
            throw error(at, "Expected positive integer, was " + el);
        }
        return raw.getAsLong();
    }

    // ---- IDs ----

    public AnatomicaId id(String key) {
        return id(key, required(key, "Expected string identifier"));
    }

    public Optional<AnatomicaId> optionalId(String key) {
        return raw(key).map(el -> id(key, el));
    }

    private AnatomicaId id(String at, JsonElement el) {
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
            throw error(at, "Expected string identifier");
        }
        return parseId(source, path(at), el.getAsString());
    }

    /** An array of IDs; empty if absent. */
    public Set<AnatomicaId> idSet(String key) {
        List<JsonElement> list = list(key);
        Set<AnatomicaId> out = new LinkedHashSet<>();
        for (int i = 0; i < list.size(); i++) {
            out.add(id(key + "[" + i + "]", list.get(i)));
        }
        return out;
    }

    /**
     * IDs or {@code #tag} IDs, as a single string or an array; validated, kept as written.
     *
     * @param required whether at least one is needed
     */
    public List<String> idOrTagList(String key, boolean required) {
        Optional<JsonElement> el = raw(key);
        List<JsonElement> list = el.isEmpty() ? List.of()
                : el.get() instanceof JsonArray array ? array.asList() : List.of(el.get());
        if (required && list.isEmpty()) {
            throw error(key, "Expected an ID, a #tag or an array of them");
        }
        List<String> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            String at = key + "[" + i + "]";
            JsonElement item = list.get(i);
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
                throw error(at, "Expected an ID or #tag string");
            }
            String raw = item.getAsString();
            boolean tag = raw.startsWith("#");
            out.add((tag ? "#" : "") + parseId(source, path(at), tag ? raw.substring(1) : raw));
        }
        return out;
    }

    // ---- whole files ----

    /** Rejects a file whose {@code schema_version} is newer than {@code max}. */
    public void requireSchemaVersion(int max) {
        OptionalInt version = optionalInteger("schema_version");
        if (version.isPresent() && version.getAsInt() > max) {
            throw error("schema_version", "Unsupported schema_version " + version.getAsInt() + " (max " + max + ")");
        }
    }
}
