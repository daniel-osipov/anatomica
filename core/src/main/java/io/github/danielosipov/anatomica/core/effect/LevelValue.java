package io.github.danielosipov.anatomica.core.effect;

import com.google.gson.JsonElement;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.data.JsonFields;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A number that depends on a level, with the shapes and semantics of Vanilla's {@code LevelBasedValue} (Spec 8.2
 * copy-count scaling). The level is the number of active copies of an implant on the body; levels below 1 count as 1.
 * JSON: a plain number, or an object whose {@code type} is {@code linear}, {@code clamped}, {@code lookup},
 * {@code fraction} or {@code levels_squared} (optionally with the {@code minecraft:} namespace).
 */
public sealed interface LevelValue {
    /** The value at {@code level}. */
    double at(int level);

    /** Whether the value is the same at every level. */
    default boolean isConstant() {
        return false;
    }

    /** A plain number. */
    static LevelValue constant(double value) {
        return new Constant(value);
    }

    record Constant(double value) implements LevelValue {
        @Override
        public double at(int level) {
            return value;
        }

        @Override
        public boolean isConstant() {
            return true;
        }
    }

    record Linear(double base, double perLevelAboveFirst) implements LevelValue {
        @Override
        public double at(int level) {
            return base + perLevelAboveFirst * (Math.max(1, level) - 1);
        }
    }

    record Clamped(LevelValue value, double min, double max) implements LevelValue {
        public Clamped {
            Objects.requireNonNull(value, "value");
            if (min > max) {
                throw new IllegalArgumentException("min must be <= max");
            }
        }

        @Override
        public double at(int level) {
            return Math.max(min, Math.min(max, value.at(level)));
        }
    }

    record Lookup(List<Double> values, LevelValue fallback) implements LevelValue {
        public Lookup {
            values = List.copyOf(values);
            Objects.requireNonNull(fallback, "fallback");
            if (values.isEmpty()) {
                throw new IllegalArgumentException("values must not be empty");
            }
        }

        @Override
        public double at(int level) {
            int l = Math.max(1, level);
            return l <= values.size() ? values.get(l - 1) : fallback.at(l);
        }
    }

    record Fraction(LevelValue numerator, LevelValue denominator) implements LevelValue {
        public Fraction {
            Objects.requireNonNull(numerator, "numerator");
            Objects.requireNonNull(denominator, "denominator");
        }

        @Override
        public double at(int level) {
            double d = denominator.at(level);
            return d == 0.0 ? 0.0 : numerator.at(level) / d;
        }
    }

    record LevelsSquared(double added) implements LevelValue {
        @Override
        public double at(int level) {
            int l = Math.max(1, level);
            return (double) l * l + added;
        }
    }

    /**
     * Parses a number or a level-based value object.
     *
     * @throws DataValidationException naming {@code field} if the shape is invalid
     */
    static LevelValue parse(String source, String field, JsonElement el) {
        if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            return new Constant(JsonFields.number(source, field, el));
        }
        if (el == null || !el.isJsonObject()) {
            throw new DataValidationException(source, field, "Expected a number or a level-based value object");
        }
        JsonFields f = JsonFields.at(source, field, el);
        String type = f.string("type");
        return f.check(() -> switch (type.startsWith("minecraft:") ? type.substring("minecraft:".length()) : type) {
            case "linear" -> new Linear(f.number("base"), f.number("per_level_above_first"));
            case "clamped" -> new Clamped(EffectJson.levelValue(f, "value"), f.number("min"), f.number("max"));
            case "lookup" -> new Lookup(Arrays.stream(f.numbers("values")).boxed().toList(),
                    EffectJson.levelValue(f, "fallback"));
            case "fraction" -> new Fraction(EffectJson.levelValue(f, "numerator"),
                    EffectJson.levelValue(f, "denominator"));
            case "levels_squared" -> new LevelsSquared(f.number("added"));
            default -> throw f.error("type", "Unknown level-based value type '" + type + "'");
        });
    }
}
