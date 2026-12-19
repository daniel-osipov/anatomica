package io.github.danielosipov.anatomica.core.condition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConditionParserTest {
    private static final BodySchema SCHEMA = AnatomicaDataPack.builtInDefault().schema();
    private static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final AnatomicaId BATTERY = AnatomicaId.of("ex", "battery");
    private static final AnatomicaId MECHANICAL = AnatomicaId.of("ex", "mechanical");
    private static final AnatomicaId ASTARTES = AnatomicaId.of("ex", "astartes_path");

    private static final ConditionParser PARSER = new ConditionParser(ConditionTypeRegistry.builtIns());

    private static Condition parse(String json) {
        JsonElement el = JsonParser.parseString(json);
        return PARSER.parse("test.json", "conditions", el);
    }

    private static ImplantInstanceRecord battery(String uuid) {
        return new ImplantInstanceRecord(UUID.fromString(uuid), BATTERY, ImplantKind.EXTENSION,
                "anatomica:torso#a", Optional.empty(), 0L, 0L, 0L, 0.0, Map.of());
    }

    private static ConditionContext ctx(BodyState state, List<ImplantInstanceRecord> installed,
                                        Optional<AnatomicaId> subject, Optional<OriginRecord> origin) {
        return new ConditionContext(
                BodyEvaluator.evaluate(state, SCHEMA, OWNER, Set.of(BATTERY)),
                installed,
                inst -> inst.implantId().equals(BATTERY) ? Set.of(MECHANICAL) : Set.of(),
                subject,
                origin);
    }

    private static ConditionContext ctx(BodyState state) {
        return ctx(state, List.of(), Optional.empty(), Optional.empty());
    }

    @Test
    void partStateAndFunctionPresent() {
        BodyState noLeftEye = BodyState.empty().withPartState(SCHEMA, CoreIds.LEFT_EYE, CorePartState.MISSING);
        Condition bothEyesNatural = parse("""
                [ {"type":"anatomica:part_state","part":"anatomica:left_eye","states":["natural"]},
                  {"type":"anatomica:part_state","part":"anatomica:right_eye","states":["natural"]} ]""");
        assertTrue(bothEyesNatural.test(ctx(BodyState.empty())));
        assertFalse(bothEyesNatural.test(ctx(noLeftEye)));

        Condition sight = parse("{\"type\":\"anatomica:function_present\",\"function\":\"anatomica:left_sight\"}");
        assertTrue(sight.test(ctx(BodyState.empty())));
        assertFalse(sight.test(ctx(noLeftEye)));
    }

    @Test
    void hasImplantSelfAndCountsAndTags() {
        Condition unique = parse("{\"type\":\"anatomica:not\",\"term\":{\"type\":\"anatomica:has_implant\",\"implant\":\"self\"}}");
        var one = List.of(battery("33333333-3333-3333-3333-333333333333"));
        assertTrue(unique.test(ctx(BodyState.empty(), List.of(), Optional.of(BATTERY), Optional.empty())));
        assertFalse(unique.test(ctx(BodyState.empty(), one, Optional.of(BATTERY), Optional.empty())));

        Condition maxOne = parse("{\"type\":\"anatomica:has_implant\",\"implant\":\"ex:battery\",\"min\":0,\"max\":1}");
        var two = List.of(battery("33333333-3333-3333-3333-333333333333"), battery("44444444-4444-4444-4444-444444444444"));
        assertTrue(maxOne.test(ctx(BodyState.empty(), one, Optional.empty(), Optional.empty())));
        assertFalse(maxOne.test(ctx(BodyState.empty(), two, Optional.empty(), Optional.empty())));

        Condition twoMechanical = parse("{\"type\":\"anatomica:has_tag\",\"tag\":\"ex:mechanical\",\"min\":2}");
        assertFalse(twoMechanical.test(ctx(BodyState.empty(), one, Optional.empty(), Optional.empty())));
        assertTrue(twoMechanical.test(ctx(BodyState.empty(), two, Optional.empty(), Optional.empty())));
    }

    @Test
    void hasImplantMayAskForOneVariant() {
        Condition scavenged = parse("""
                {"type":"anatomica:has_implant","implant":"ex:battery","variant":"scavenged"}""");
        ImplantInstanceRecord base = battery("33333333-3333-3333-3333-333333333333");
        ImplantInstanceRecord variant = base.toBuilder().variant(Optional.of("scavenged")).build();
        assertFalse(scavenged.test(ctx(BodyState.empty(), List.of(base), Optional.empty(), Optional.empty())));
        assertTrue(scavenged.test(ctx(BodyState.empty(), List.of(base, variant), Optional.empty(), Optional.empty())));
        Condition any = parse("{\"type\":\"anatomica:has_implant\",\"implant\":\"ex:battery\",\"min\":2}");
        assertTrue(any.test(ctx(BodyState.empty(), List.of(base, variant), Optional.empty(), Optional.empty())));
        assertThrows(DataValidationException.class, () -> parse("""
                {"type":"anatomica:has_implant","implant":"ex:battery","variant":3}"""));
    }

    @Test
    void markersUnmodifiedOriginAndBooleanOps() {
        BodyState marked = new BodyState(BodyState.FORMAT_VERSION, Map.of(), Map.of(ASTARTES, ""), Map.of(),
                0L, 0L, Map.of(), Map.of());
        Condition noAstartes = parse("{\"type\":\"anatomica:not\",\"term\":{\"type\":\"anatomica:marker\",\"marker\":\"ex:astartes_path\"}}");
        assertTrue(noAstartes.test(ctx(BodyState.empty())));
        assertFalse(noAstartes.test(ctx(marked)));

        Condition unmodified = parse("{\"type\":\"anatomica:body_unmodified\",\"ignored_markers\":[\"ex:astartes_path\"]}");
        assertTrue(unmodified.test(ctx(marked)));
        assertFalse(parse("{\"type\":\"anatomica:body_unmodified\"}").test(ctx(marked)));

        Condition sameOrigin = parse("{\"type\":\"anatomica:origin_matches_recipient\"}");
        var own = Optional.<OriginRecord>of(new OriginRecord.Player(OWNER, Optional.empty()));
        var foreign = Optional.<OriginRecord>of(new OriginRecord.Player(UUID.randomUUID(), Optional.empty()));
        assertTrue(sameOrigin.test(ctx(BodyState.empty(), List.of(), Optional.empty(), own)));
        assertFalse(sameOrigin.test(ctx(BodyState.empty(), List.of(), Optional.empty(), foreign)));
        assertFalse(sameOrigin.test(ctx(BodyState.empty())));

        Condition either = parse("{\"type\":\"anatomica:or\",\"terms\":[{\"type\":\"anatomica:marker\",\"marker\":\"ex:astartes_path\"},{\"type\":\"anatomica:body_unmodified\"}]}");
        assertTrue(either.test(ctx(BodyState.empty())));
        assertTrue(either.test(ctx(marked)));
    }

    @Test
    void customTypesPlugInAndUnknownTypesFailWithFieldPath() {
        AnatomicaId customId = AnatomicaId.of("ex", "always_false");
        ConditionTypeRegistry registry = ConditionTypeRegistry.builtIns()
                .with(customId, (source, field, json, parser) -> new Condition() {
                    @Override public AnatomicaId typeId() { return customId; }
                    @Override public boolean test(ConditionContext c) { return false; }
                });
        Condition c = new ConditionParser(registry).parse("t.json", "conditions",
                JsonParser.parseString("{\"type\":\"ex:always_false\"}"));
        assertEquals(customId, c.typeId());
        assertFalse(c.test(ctx(BodyState.empty())));

        DataValidationException ex = assertThrows(DataValidationException.class,
                () -> parse("{\"type\":\"ex:nope\"}"));
        assertEquals("conditions.type", ex.field());
        DataValidationException nested = assertThrows(DataValidationException.class,
                () -> parse("[{\"type\":\"anatomica:marker\"}]"));
        assertEquals("conditions[0].marker", nested.field());
    }
    @Test
    void cooldownSinceLastProcedureAndSinceImplantUseTheSelectedClock() {
        BodyState operated = new BodyState(BodyState.FORMAT_VERSION, Map.of(), Map.of(), Map.of(), 1000L, 50L,
                Map.of(), Map.of());
        Condition sinceProcedure = parse("""
                {"type":"anatomica:cooldown","since":"last_procedure","clock":"play_time","ticks":100}""");
        assertFalse(sinceProcedure.test(timed(operated, List.of(), 999_999L, 149L)), "world time races ahead offline");
        assertTrue(sinceProcedure.test(timed(operated, List.of(), 0L, 150L)));
        assertTrue(sinceProcedure.test(timed(BodyState.empty(), List.of(), 0L, 0L)), "never operated");

        ImplantInstanceRecord installed = new ImplantInstanceRecord(UUID.fromString("00000000-0000-0000-0000-000000000001"),
                BATTERY, ImplantKind.EXTENSION, "anatomica:torso#a", Optional.empty(), 2000L, 10L, 0L, 0.0, Map.of());
        Condition sinceBattery = parse("""
                {"type":"anatomica:cooldown","since":"implant","implant":"ex:battery","clock":"world_time","ticks":500}""");
        assertFalse(sinceBattery.test(timed(BodyState.empty(), List.of(installed), 2499L, 0L)));
        assertTrue(sinceBattery.test(timed(BodyState.empty(), List.of(installed), 2500L, 0L)));
        assertFalse(sinceBattery.test(timed(BodyState.empty(), List.of(), 99_999L, 0L)), "implant absent");

        assertThrows(DataValidationException.class, () -> parse("""
                {"type":"anatomica:cooldown","since":"implant","clock":"world_time","ticks":5}"""));
        assertThrows(DataValidationException.class, () -> parse("""
                {"type":"anatomica:cooldown","since":"last_procedure","clock":"moon","ticks":5}"""));
    }

    private static ConditionContext timed(BodyState state, List<ImplantInstanceRecord> installed, long world, long play) {
        return new ConditionContext(
                BodyEvaluator.evaluate(state, SCHEMA, OWNER, Set.of(BATTERY)),
                installed,
                id -> Set.of(),
                Optional.empty(),
                Optional.empty(),
                new ConditionContext.Time(new io.github.danielosipov.anatomica.core.body.BodyClock() {
                    @Override
                    public long worldTime() {
                        return world;
                    }

                    @Override
                    public long playTime() {
                        return play;
                    }
                }, state.lastProcedureWorldTime(), state.lastProcedurePlayTime()));
    }

    @Test
    void functionsMissingMatchesAllAnyAndExactlyOne() {
        BodyState noLeftEye = BodyState.empty().withPartState(SCHEMA, CoreIds.LEFT_EYE, CorePartState.MISSING);
        BodyState blind = noLeftEye.withPartState(SCHEMA, CoreIds.RIGHT_EYE, CorePartState.MISSING);
        String fns = "\"functions\":[\"anatomica:left_sight\",\"anatomica:right_sight\"]";
        Condition all = parse("{\"type\":\"anatomica:functions_missing\"," + fns + "}");
        Condition any = parse("{\"type\":\"anatomica:functions_missing\"," + fns + ",\"match\":\"any\"}");
        Condition one = parse("{\"type\":\"anatomica:functions_missing\"," + fns + ",\"match\":\"exactly_one\"}");

        assertFalse(all.test(ctx(BodyState.empty())));
        assertFalse(all.test(ctx(noLeftEye)));
        assertTrue(all.test(ctx(blind)));
        assertFalse(any.test(ctx(BodyState.empty())));
        assertTrue(any.test(ctx(noLeftEye)));
        assertTrue(any.test(ctx(blind)));
        assertTrue(one.test(ctx(noLeftEye)));
        assertFalse(one.test(ctx(blind)));

        assertThrows(DataValidationException.class,
                () -> parse("{\"type\":\"anatomica:functions_missing\"," + fns + ",\"match\":\"most\"}"));
        assertThrows(DataValidationException.class,
                () -> parse("{\"type\":\"anatomica:functions_missing\",\"functions\":[]}"));
    }

    @Test
    void staticRegistryRejectsClockConditions() {
        ConditionParser staticParser = new ConditionParser(ConditionTypeRegistry.staticBuiltIns());
        assertTrue(staticParser.parse("d.json", "condition", JsonParser.parseString(
                "{\"type\":\"anatomica:not\",\"term\":{\"type\":\"anatomica:function_present\","
                        + "\"function\":\"anatomica:circulation\"}}")).test(ctx(BodyState.empty())) == false);
        DataValidationException ex = assertThrows(DataValidationException.class, () -> staticParser.parse("d.json",
                "condition", JsonParser.parseString(
                        "{\"type\":\"anatomica:cooldown\",\"since\":\"last_procedure\",\"clock\":\"world_time\",\"ticks\":1}")));
        assertTrue(ex.getMessage().contains("anatomica:cooldown"), ex.getMessage());
    }

    @Test
    void countsAndTicksAreNeverTruncated() {
        ConditionParser parser = new ConditionParser(ConditionTypeRegistry.builtIns());
        for (String json : List.of(
                "{\"type\":\"anatomica:has_tag\",\"tag\":\"ex:t\",\"min\":1.7}",
                "{\"type\":\"anatomica:cooldown\",\"since\":\"last_procedure\",\"clock\":\"world_time\",\"ticks\":0.5}")) {
            assertThrows(DataValidationException.class,
                    () -> parser.parse("c.json", "conditions", JsonParser.parseString(json)), json);
        }
    }
}
