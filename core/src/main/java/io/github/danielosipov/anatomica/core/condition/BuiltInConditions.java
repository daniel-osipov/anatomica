package io.github.danielosipov.anatomica.core.condition;

import io.github.danielosipov.anatomica.core.time.ClockKind;
import java.util.OptionalLong;
import com.google.gson.JsonElement;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.EvaluatedPart;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.data.JsonFields;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Function;

/**
 * Built-in {@code anatomica:*} condition types (Spec 5).
 */
final class BuiltInConditions {
    static final AnatomicaId AND = CoreIds.id("and");
    static final AnatomicaId OR = CoreIds.id("or");
    static final AnatomicaId NOT = CoreIds.id("not");
    static final AnatomicaId PART_STATE = CoreIds.id("part_state");
    static final AnatomicaId HAS_IMPLANT = CoreIds.id("has_implant");
    static final AnatomicaId HAS_TAG = CoreIds.id("has_tag");
    static final AnatomicaId MARKER = CoreIds.id("marker");
    static final AnatomicaId BODY_UNMODIFIED = CoreIds.id("body_unmodified");
    static final AnatomicaId ORIGIN_MATCHES_RECIPIENT = CoreIds.id("origin_matches_recipient");
    static final AnatomicaId FUNCTION_PRESENT = CoreIds.id("function_present");
    static final AnatomicaId COOLDOWN = CoreIds.id("cooldown");
    static final AnatomicaId FUNCTIONS_MISSING = CoreIds.id("functions_missing");

    private static final String SELF = "self";

    private BuiltInConditions() {}

    static Map<AnatomicaId, ConditionTypeRegistry.Factory> factories() {
        Map<AnatomicaId, ConditionTypeRegistry.Factory> f = new LinkedHashMap<>();
        f.put(AND, (src, field, json, p) -> new And(terms(JsonFields.at(src, field, json), p)));
        f.put(OR, (src, field, json, p) -> new Or(terms(JsonFields.at(src, field, json), p)));
        f.put(NOT, (src, field, json, p) -> {
            JsonFields in = JsonFields.at(src, field, json);
            return new Not(p.parse(src, in.path("term"),
                    in.raw("term").orElseThrow(() -> in.error("term", "Missing negated condition"))));
        });
        f.put(PART_STATE, reading(BuiltInConditions::partState));
        f.put(HAS_IMPLANT, reading(BuiltInConditions::hasImplant));
        f.put(HAS_TAG, reading(in -> new HasTag(in.id("tag"), min(in), in.optionalInteger("max"))));
        f.put(MARKER, reading(in -> new Marker(in.id("marker"), in.optionalId("part"))));
        f.put(BODY_UNMODIFIED, reading(in -> new BodyUnmodified(in.idSet("ignored_markers"))));
        f.put(ORIGIN_MATCHES_RECIPIENT, reading(in -> new OriginMatchesRecipient()));
        f.put(FUNCTION_PRESENT, reading(in -> new FunctionPresent(in.id("function"))));
        f.put(COOLDOWN, reading(BuiltInConditions::cooldown));
        f.put(FUNCTIONS_MISSING, reading(BuiltInConditions::functionsMissing));
        return f;
    }

    /** A condition without nested conditions. */
    private static ConditionTypeRegistry.Factory reading(Function<JsonFields, Condition> read) {
        return (src, field, json, p) -> read.apply(JsonFields.at(src, field, json));
    }

    private static List<Condition> terms(JsonFields in, ConditionParser p) {
        JsonElement terms = in.raw("terms").filter(JsonElement::isJsonArray)
                .orElseThrow(() -> in.error("terms", "Expected JSON array of conditions"));
        return ((And) p.parse(in.source(), in.path("terms"), terms)).terms();
    }

    private static int min(JsonFields in) {
        // A count condition without "min" asks for presence: at least one.
        return in.optionalInteger("min").orElse(1);
    }

    private static Condition partState(JsonFields in) {
        Set<CorePartState> states = EnumSet.noneOf(CorePartState.class);
        in.stringList("states").forEach(raw -> states.add(in.check("states", () -> CorePartState.fromWire(raw))));
        return new PartState(in.id("part"), states);
    }

    private static Condition hasImplant(JsonFields in) {
        Optional<AnatomicaId> implant = SELF.equals(in.string("implant")) ? Optional.empty() : in.optionalId("implant");
        return new HasImplant(implant, in.optionalString("variant"), min(in), in.optionalInteger("max"));
    }

    private static Condition functionsMissing(JsonFields in) {
        Set<AnatomicaId> functions = in.idSet("functions");
        if (functions.isEmpty()) {
            throw in.error("functions", "Expected at least one function");
        }
        FunctionsMissing.Match match = in.choice("match", FunctionsMissing.Match.ALL, FunctionsMissing.Match.values(),
                value -> value.name().toLowerCase(Locale.ROOT));
        return new FunctionsMissing(Set.copyOf(functions), match);
    }

    private static Condition cooldown(JsonFields in) {
        Optional<AnatomicaId> implant = switch (in.string("since", "")) {
            case "last_procedure" -> Optional.empty();
            case "implant" -> Optional.of(in.id("implant"));
            default -> throw in.error("since", "Expected \"last_procedure\" or \"implant\"");
        };
        return new Cooldown(implant, in.choice("clock", ClockKind::fromWire), in.integer("ticks", 0, Integer.MAX_VALUE));
    }

    private static boolean inRange(long count, int min, OptionalInt max) {
        return count >= min && (max.isEmpty() || count <= max.getAsInt());
    }

    /**
     * At least {@code ticks} have passed on {@code clock} since the body's last procedure (true if it never had
     * one) or since the latest installation of {@code implant} (false if none is installed).
     */
    record Cooldown(Optional<AnatomicaId> implant, ClockKind clock, long ticks) implements Condition {
        @Override
        public AnatomicaId typeId() {
            return COOLDOWN;
        }

        @Override
        public boolean test(ConditionContext context) {
            ConditionContext.Time time = context.time();
            long now = clock.read(time.clock());
            long anchor;
            if (implant.isEmpty()) {
                if (!time.hadProcedure()) {
                    return true;
                }
                anchor = clock.pick(time.lastProcedureWorldTime(), time.lastProcedurePlayTime());
            } else {
                OptionalLong latest = context.installed().stream()
                        .filter(inst -> inst.implantId().equals(implant.get()))
                        .mapToLong(inst -> clock.pick(inst.installedWorldTime(), inst.installedPlayTime()))
                        .max();
                if (latest.isEmpty()) {
                    return false;
                }
                anchor = latest.getAsLong();
            }
            return ClockKind.elapsed(anchor, now) >= ticks;
        }
    }

    record And(List<Condition> terms) implements Condition {
        And {
            terms = List.copyOf(terms);
        }

        @Override public AnatomicaId typeId() { return AND; }

        @Override
        public boolean test(ConditionContext c) {
            return terms.stream().allMatch(t -> t.test(c));
        }
    }

    record Or(List<Condition> terms) implements Condition {
        Or {
            terms = List.copyOf(terms);
        }

        @Override public AnatomicaId typeId() { return OR; }

        @Override
        public boolean test(ConditionContext c) {
            return terms.stream().anyMatch(t -> t.test(c));
        }
    }

    record Not(Condition term) implements Condition {
        @Override public AnatomicaId typeId() { return NOT; }

        @Override
        public boolean test(ConditionContext c) {
            return !term.test(c);
        }
    }

    record PartState(AnatomicaId part, Set<CorePartState> states) implements Condition {
        @Override public AnatomicaId typeId() { return PART_STATE; }

        @Override
        public boolean test(ConditionContext c) {
            return c.body().part(part).map(EvaluatedPart::state).filter(states::contains).isPresent();
        }
    }

    /** {@code implant} empty means {@code "self"}; {@code variant} empty matches every variant. */
    record HasImplant(Optional<AnatomicaId> implant, Optional<String> variant, int min, OptionalInt max) implements Condition {
        @Override public AnatomicaId typeId() { return HAS_IMPLANT; }

        @Override
        public boolean test(ConditionContext c) {
            Optional<AnatomicaId> target = implant.isPresent() ? implant : c.subjectImplant();
            if (target.isEmpty()) {
                return inRange(0, min, max);
            }
            long count = c.installed().stream().filter(i -> i.implantId().equals(target.get())
                    && (variant.isEmpty() || variant.equals(i.variant()))).count();
            return inRange(count, min, max);
        }
    }

    record HasTag(AnatomicaId tag, int min, OptionalInt max) implements Condition {
        @Override public AnatomicaId typeId() { return HAS_TAG; }

        @Override
        public boolean test(ConditionContext c) {
            long count = c.installed().stream()
                    .filter(inst -> c.tagsOf().apply(inst).contains(tag))
                    .count();
            return inRange(count, min, max);
        }
    }

    record Marker(AnatomicaId marker, Optional<AnatomicaId> part) implements Condition {
        @Override public AnatomicaId typeId() { return MARKER; }

        @Override
        public boolean test(ConditionContext c) {
            return part.isEmpty()
                    ? c.body().markers().contains(marker)
                    : c.body().part(part.get()).map(p -> p.markers().contains(marker)).orElse(false);
        }
    }

    record BodyUnmodified(Set<AnatomicaId> ignoredMarkers) implements Condition {
        BodyUnmodified {
            ignoredMarkers = Set.copyOf(ignoredMarkers);
        }

        @Override public AnatomicaId typeId() { return BODY_UNMODIFIED; }

        @Override
        public boolean test(ConditionContext c) {
            return c.body().isUnmodified(ignoredMarkers);
        }
    }

    record OriginMatchesRecipient() implements Condition {
        @Override public AnatomicaId typeId() { return ORIGIN_MATCHES_RECIPIENT; }

        @Override
        public boolean test(ConditionContext c) {
            return c.subjectOrigin()
                    .filter(o -> o instanceof OriginRecord.Player player && player.uuid().equals(c.body().ownerId()))
                    .isPresent();
        }
    }

    record FunctionPresent(AnatomicaId function) implements Condition {
        @Override public AnatomicaId typeId() { return FUNCTION_PRESENT; }

        @Override
        public boolean test(ConditionContext c) {
            return c.body().functions().contains(function);
        }
    }

    /** How many of {@code functions} the body lacks: all, at least one, or exactly one (Spec 9.1). */
    record FunctionsMissing(Set<AnatomicaId> functions, Match match) implements Condition {
        enum Match { ALL, ANY, EXACTLY_ONE }

        @Override public AnatomicaId typeId() { return FUNCTIONS_MISSING; }

        @Override
        public boolean test(ConditionContext c) {
            long missing = functions.stream().filter(fn -> !c.body().functions().contains(fn)).count();
            return switch (match) {
                case ALL -> missing == functions.size();
                case ANY -> missing > 0;
                case EXACTLY_ONE -> missing == 1;
            };
        }
    }
}
