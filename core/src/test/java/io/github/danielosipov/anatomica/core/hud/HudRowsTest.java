package io.github.danielosipov.anatomica.core.hud;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.M3Fixtures;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ClientDataPack;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HudRowsTest {
    private static final AnatomicaId VISOR = AnatomicaId.of("ex", "visor");
    private static final AnatomicaId COOLANT = AnatomicaId.of("ex", "coolant");
    private static final UUID A = new UUID(0L, 10L);
    private static final UUID B = new UUID(0L, 11L);

    private static final String VISOR_JSON = """
            {"kind":"extension","slot_categories":["ex:torso_mount"],
             "effects":{"scan":{"type":"anatomica:active_ability","cooldown":20},
                        "jump":{"type":"anatomica:active_ability","input":"mid_air_jump","cooldown":20},
                        "lens":{"type":"anatomica:active_ability","mode":"toggle"},
                        "zoom":{"type":"anatomica:zoom","levels":[0.5]}},
             "hud":{"e":{"type":"resource","resource":"ex:energy"},"j":{"type":"cooldown","ability":"jump"},
                    "l":{"type":"toggle","ability":"lens"}}}""";

    private static AnatomicaDataPack pack() {
        return M3Fixtures.packWith(Map.of(VISOR, TestFixtures.named("ex:visor", VISOR_JSON)), Map.of(COOLANT,
                TestFixtures.named("ex:coolant", "{\"mode\":\"pool\",\"base_max\":5,\"hud\":\"always\"}")));
    }

    private static BodyState body(Map<UUID, AnatomicaId> implants) {
        Map<UUID, ImplantInstanceRecord> out = new LinkedHashMap<>();
        char slot = 'a';
        for (Map.Entry<UUID, AnatomicaId> e : implants.entrySet()) {
            out.put(e.getKey(), ImplantInstanceRecord.builder(e.getKey(), e.getValue(), ImplantKind.EXTENSION,
                    "anatomica:torso#" + slot++).build());
        }
        return BodyState.empty().withImplants(out);
    }

    private static EvaluatedBody evaluate(BodyState state) {
        return BodyEvaluator.evaluate(state, pack(), new UUID(0L, 1L));
    }

    @Test
    void hotkeysAndHudBlocksGiveOneRowPerAbility() {
        BodyState state = body(Map.of(A, VISOR));
        AnatomicaId lens = AnatomicaId.of("ex", "lens");
        AnatomicaId zoom = AnatomicaId.of("ex", "zoom");
        state = state.withImplant(state.implants().get(A).withHotkeys(Map.of(lens, Hotkey.parse("g"), zoom,
                Hotkey.parse("c"), AnatomicaId.of("ex", "gone"), Hotkey.parse("h"))));
        assertEquals(List.of(new HudRows.AbilityRow(A, lens), new HudRows.AbilityRow(A, zoom),
                new HudRows.AbilityRow(A, AnatomicaId.of("ex", "jump"))),
                HudRows.abilities(pack(), state, evaluate(state)));
        assertEquals(Set.of(M3Fixtures.ENERGY), HudRows.requestedResources(pack(), state, evaluate(state)));
    }

    @Test
    void theClientKnowsHudBlocks() {
        AnatomicaDataPack client = ClientDataPack.fromEntries(ClientDataPack.entries(pack()), w -> {
            throw new AssertionError(w);
        });
        BodyState state = body(Map.of(A, VISOR));
        assertEquals(Set.of(M3Fixtures.ENERGY), HudRows.requestedResources(client, state, evaluate(state)));
    }

    @Test
    void poolsShowOnlyWhenRelevant() {
        BodyState none = BodyState.empty();
        Map<AnatomicaId, ResourceHud.Rule> rules = ResourceHud.rules(pack(), none, evaluate(none));
        assertEquals(ResourceHud.Rule.WHEN_NOT_FULL, rules.get(M3Fixtures.ENERGY));
        assertEquals(ResourceHud.Rule.ALWAYS, rules.get(COOLANT));
        assertEquals(ResourceHud.Rule.NEVER, rules.get(M3Fixtures.CAPACITY), "allocations only on request");

        BodyState battery = body(Map.of(B, M3Fixtures.BATTERY));
        assertEquals(ResourceHud.Rule.ALWAYS, ResourceHud.rules(pack(), battery, evaluate(battery)).get(M3Fixtures.ENERGY));
        BodyState lamp = body(Map.of(B, M3Fixtures.LAMP));
        assertEquals(ResourceHud.Rule.ALWAYS, ResourceHud.rules(pack(), lamp, evaluate(lamp)).get(M3Fixtures.ENERGY),
                "ability costs count as use");

        assertTrue(ResourceHud.Rule.WHEN_NOT_FULL.shows(4.0, 5.0));
        assertFalse(ResourceHud.Rule.WHEN_NOT_FULL.shows(5.0, 5.0));
        assertFalse(ResourceHud.Rule.ALWAYS.shows(0.0, 0.0), "a pool without capacity has nothing to show");
    }

    @Test
    void invalidHudBlocksNameTheField() {
        rejected("hud.x.type", "{\"type\":\"gauge\"}");
        rejected("hud.x.ability", "{\"type\":\"toggle\",\"ability\":\"scan\"}");
        rejected("hud.x.ability", "{\"type\":\"cooldown\",\"ability\":\"nope\"}");
        rejected("hud.x.ability", "{\"type\":\"cooldown\",\"ability\":\"lens\"}");
        rejected("hud.x.resource", "{\"type\":\"resource\",\"resource\":\"ex:nope\"}");
    }

    private static void rejected(String field, String item) {
        JsonObject json = JsonParser.parseString(VISOR_JSON).getAsJsonObject();
        JsonObject hud = new JsonObject();
        hud.add("x", JsonParser.parseString(item));
        json.add("hud", hud);
        List<String> errors = new ArrayList<>();
        M3Fixtures.packWith(Map.of(VISOR, new NamedJson("ex:visor", json)), Map.of(), errors);
        assertTrue(errors.stream().anyMatch(e -> e.contains(field)), errors.toString());
    }
}
