package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.MaturationRecord;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BodyStorageV1Test {

    @Test
    void emptyStateSerializesCompactlyAndRoundTrips() {
        JsonObject json = BodyJsonCodec.toJson(BodyState.empty());
        assertEquals(1, json.get("format_version").getAsInt());
        assertEquals(1, json.size());

        BodyState decoded = BodyJsonCodec.fromJson(json);
        assertEquals(BodyState.empty(), decoded);
    }

    @Test
    void fullStorageFormatV1RoundTripsLosslesslyIncludingUnknownEntries() {
        UUID donorId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        UUID instId = UUID.fromString("33333333-3333-3333-3333-333333333333");
        AnatomicaId unknownPart = AnatomicaId.parse("removedmod:wing");

        BodyState original = new BodyState(
                BodyState.FORMAT_VERSION,
                Map.of(
                        CoreIds.LEFT_ARM, new PartRecord(
                                CorePartState.NATURAL,
                                new OriginRecord.Player(donorId, Optional.of("jeb_")),
                                Optional.empty(),
                                Map.of(CoreIds.PERMANENT_MARKER, "sacrificed")
                        ),
                        unknownPart, new PartRecord(
                                CorePartState.REPLACED,
                                new OriginRecord.Mob(AnatomicaId.parse("minecraft:zombie")),
                                Optional.of(instId),
                                Map.of()
                        )
                ),
                Map.of(AnatomicaId.parse("spacemarine:astartes_path"), ""),
                Map.of(instId, new ImplantInstanceRecord(
                        instId,
                        AnatomicaId.parse("removedmod:servo_wing"),
                        ImplantKind.REPLACEMENT,
                        "part:removedmod:wing",
                        Optional.of(new OriginRecord.Player(donorId, Optional.empty())),
                        1200L,
                        400L,
                        1500L,
                        42.5,
                        Map.of("growth", new MaturationRecord(100L, 50L, 300L, 2))
                )),
                1200L,
                400L,
                Map.of(AnatomicaId.parse("cyber:energy"), new PoolResourceRecord(88.0, 1205L)),
                Map.of(AnatomicaId.parse("anatomica:no_circulation"), 140)
        );

        JsonObject json = BodyJsonCodec.toJson(original);
        BodyState decoded = BodyJsonCodec.fromJson(json);

        assertEquals(original, decoded);
    }

    @Test
    void rejectsUnsupportedFutureFormatVersion() {
        JsonObject future = JsonParser.parseString("{\"format_version\": 99}").getAsJsonObject();
        assertThrows(UnsupportedStorageVersionException.class, () -> BodyJsonCodec.fromJson(future));
    }

    @Test
    void appearanceProjectionExcludesInternalOrgansMarkersAndInternalImplants() {
        UUID instId = UUID.randomUUID();
        BodyState state = new BodyState(
                BodyState.FORMAT_VERSION,
                Map.of(
                        CoreIds.LEFT_ARM, new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), Map.of(CoreIds.PERMANENT_MARKER, "")),
                        CoreIds.HEART, new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), Map.of())
                ),
                Map.of(AnatomicaId.parse("spacemarine:astartes_path"), "1"),
                Map.of(instId, new ImplantInstanceRecord(
                        instId, AnatomicaId.parse("spacemarine:secondary_heart"), ImplantKind.EXTENSION,
                        "part:anatomica:torso/slot:core_0", Optional.empty(), 10L, 10L, 0L, 0.0, Map.of())),
                10L,
                10L,
                Map.of(),
                Map.of()
        );

        EvaluatedBody evaluated = BodyEvaluator.evaluate(state, AnatomicaDataPack.builtInDefault().schema(), UUID.randomUUID(), Set.of());
        BodyAppearance appearance = evaluated.appearance();

        assertEquals(Set.of(CoreIds.LEFT_ARM, CoreIds.RIGHT_ARM, CoreIds.LEFT_LEG, CoreIds.RIGHT_LEG),
                appearance.visibleParts().keySet());
        assertTrue(appearance.isPartMissing(CoreIds.LEFT_ARM));
        assertFalse(appearance.visibleParts().containsKey(CoreIds.HEART));
        assertFalse(appearance.legless());
    }

    @Test
    void ignoresLegacyOriginSlimKey() {
        JsonObject json = JsonParser.parseString("""
                {
                  "format_version": 1,
                  "parts": {
                    "anatomica:left_arm": {
                      "state": "natural",
                      "origin": {
                        "kind": "player",
                        "uuid": "22222222-2222-2222-2222-222222222222",
                        "slim": 1
                      }
                    },
                    "anatomica:right_arm": {
                      "state": "natural",
                      "origin": {
                        "kind": "player",
                        "uuid": "22222222-2222-2222-2222-222222222222",
                        "slim": 0
                      }
                    }
                  }
                }
                """).getAsJsonObject();

        BodyState decoded = BodyJsonCodec.fromJson(json);
        UUID donor = UUID.fromString("22222222-2222-2222-2222-222222222222");
        assertEquals(new OriginRecord.Player(donor, Optional.empty()), decoded.parts().get(CoreIds.LEFT_ARM).origin());
        assertEquals(new OriginRecord.Player(donor, Optional.empty()), decoded.parts().get(CoreIds.RIGHT_ARM).origin());
    }

    @Test
    void rejectsMissingRequiredFieldsWithFieldNamedIllegalArgumentException() {
        JsonObject missingOriginUuid = JsonParser.parseString("""
                {
                  "format_version": 1,
                  "parts": {
                    "anatomica:left_arm": {
                      "state": "natural",
                      "origin": { "kind": "player" }
                    }
                  }
                }
                """).getAsJsonObject();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> BodyJsonCodec.fromJson(missingOriginUuid)
        );
        assertTrue(ex.getMessage().contains("uuid"), "Expected field name in error: " + ex.getMessage());
    }
    @Test
    void inactiveReasonsAndTogglesRoundTripWithDisabledInItsLegacyField() {
        UUID instId = UUID.randomUUID();
        AnatomicaId emp = AnatomicaId.parse("cyber:emp");
        AnatomicaId vision = AnatomicaId.parse("cyber:vision");
        ImplantInstanceRecord inst = new ImplantInstanceRecord(
                instId, AnatomicaId.parse("cyber:eye"), ImplantKind.EXTENSION, "part:anatomica:torso/slot:a",
                Optional.empty(), 10L, 10L, 0L, 0.0, Map.of())
                .withDisabledUntilWorldTime(300L)
                .withInactiveReasons(Map.of(CoreIds.DISABLED_REASON, 300L, emp, 0L))
                .withToggles(Map.of(vision, false));
        BodyState state = new BodyState(BodyState.FORMAT_VERSION, Map.of(), Map.of(), Map.of(instId, inst),
                0L, 0L, Map.of(), Map.of());

        JsonObject obj = BodyJsonCodec.toJson(state).getAsJsonObject("implants").getAsJsonObject(instId.toString());
        assertEquals(300L, obj.get("disabled_until_world_time").getAsLong());
        assertEquals(0L, obj.getAsJsonObject("inactive_reasons").get("cyber:emp").getAsLong());
        assertFalse(obj.getAsJsonObject("inactive_reasons").has("anatomica:disabled"));
        assertFalse(obj.getAsJsonObject("toggles").get("cyber:vision").getAsBoolean());
        assertEquals(state, BodyJsonCodec.fromJson(BodyJsonCodec.toJson(state)));

        ImplantInstanceRecord plain = inst.withInactiveReasons(Map.of()).withToggles(Map.of());
        JsonObject plainObj = BodyJsonCodec.toJson(new BodyState(BodyState.FORMAT_VERSION, Map.of(), Map.of(),
                Map.of(instId, plain), 0L, 0L, Map.of(), Map.of()))
                .getAsJsonObject("implants").getAsJsonObject(instId.toString());
        assertFalse(plainObj.has("inactive_reasons"));
        assertFalse(plainObj.has("toggles"));
        assertFalse(plainObj.has("disabled_until_world_time"));
    }

    @Test
    void anOpenEndedDisableSurvivesSaving() {
        UUID instId = UUID.randomUUID();
        ImplantInstanceRecord inst = new ImplantInstanceRecord(
                instId, AnatomicaId.parse("cyber:eye"), ImplantKind.EXTENSION, "part:anatomica:torso/slot:a",
                Optional.empty(), 10L, 10L, 0L, 0.0, Map.of())
                .withInactiveReasons(Map.of(CoreIds.DISABLED_REASON, 0L));
        BodyState state = new BodyState(BodyState.FORMAT_VERSION, Map.of(), Map.of(), Map.of(instId, inst),
                0L, 0L, Map.of(), Map.of());

        BodyState back = BodyJsonCodec.fromJson(BodyJsonCodec.toJson(state));
        assertEquals(Map.of(CoreIds.DISABLED_REASON, 0L), back.implants().get(instId).inactiveReasons(),
                "relogging must not clear an open disable");
    }

    @Test
    void abilityCooldownsRoundTripAndAreOmittedWhenEmpty() {
        UUID instId = UUID.randomUUID();
        AnatomicaId boost = AnatomicaId.parse("cyber:boost");
        ImplantInstanceRecord withCooldown = new ImplantInstanceRecord(
                instId, AnatomicaId.parse("cyber:arm"), ImplantKind.EXTENSION, "part:anatomica:torso/slot:a",
                Optional.empty(), 10L, 10L, 0L, 0.0, Map.of())
                .withAbilityCooldowns(Map.of(boost, 500L));
        BodyState state = new BodyState(BodyState.FORMAT_VERSION, Map.of(), Map.of(), Map.of(instId, withCooldown),
                0L, 0L, Map.of(), Map.of());

        JsonObject json = BodyJsonCodec.toJson(state);
        assertEquals(500L, json.getAsJsonObject("implants").getAsJsonObject(instId.toString())
                .getAsJsonObject("ability_cooldowns").get("cyber:boost").getAsLong());
        assertEquals(state, BodyJsonCodec.fromJson(json));

        BodyState noCooldown = new BodyState(BodyState.FORMAT_VERSION, Map.of(), Map.of(),
                Map.of(instId, withCooldown.withAbilityCooldowns(Map.of())), 0L, 0L, Map.of(), Map.of());
        JsonObject plain = BodyJsonCodec.toJson(noCooldown);
        assertFalse(plain.getAsJsonObject("implants").getAsJsonObject(instId.toString()).has("ability_cooldowns"));
        assertEquals(Map.of(), BodyJsonCodec.fromJson(plain).implants().get(instId).abilityCooldowns());
    }

    @Test
    void hotkeysRoundTripAndOldOrMalformedOnesAreIgnored() {
        UUID instId = UUID.randomUUID();
        AnatomicaId boost = AnatomicaId.parse("cyber:boost");
        ImplantInstanceRecord inst = ImplantInstanceRecord.builder(instId, AnatomicaId.parse("cyber:arm"),
                ImplantKind.EXTENSION, "anatomica:torso#a").hotkeys(Map.of(boost, Hotkey.parse("ctrl+mouse4"))).build();
        BodyState state = BodyState.empty().withImplants(Map.of(instId, inst));
        JsonObject json = BodyJsonCodec.toJson(state);
        JsonObject raw = json.getAsJsonObject("implants").getAsJsonObject(instId.toString());
        assertEquals("ctrl+mouse4", raw.getAsJsonObject("ability_hotkeys").get("cyber:boost").getAsString());
        assertEquals(state, BodyJsonCodec.fromJson(json));

        raw.getAsJsonObject("ability_hotkeys").addProperty("cyber:dash", "warp+9");
        raw.getAsJsonObject("ability_hotkeys").addProperty("cyber:zap", 7);
        json.add("ability_bindings", JsonParser.parseString(
                "{\"0\":{\"instance_id\":\"" + instId + "\",\"ability_id\":\"cyber:boost\"}}"));
        assertEquals(state, BodyJsonCodec.fromJson(json), "a broken hotkey must not cost the player their body");
    }

    @Test
    void storedItemsRoundTripOpaquelyAndCanBeStripped() {
        UUID instId = UUID.randomUUID();
        com.google.gson.JsonElement item = com.google.gson.JsonParser.parseString(
                "{\"id\":\"mod:gone\",\"count\":1,\"components\":{\"mod:data\":{\"x\":[1,2]}}}");
        ImplantInstanceRecord inst = new ImplantInstanceRecord(instId, AnatomicaId.parse("cyber:arm"),
                ImplantKind.EXTENSION, "anatomica:torso#a", Optional.empty(), 10L, 10L, 0L, 0.0, Map.of())
                .withStoredItem(Optional.of(io.github.danielosipov.anatomica.core.implant.StoredItem.of(item)));
        BodyState state = new BodyState(BodyState.FORMAT_VERSION, Map.of(), Map.of(), Map.of(instId, inst),
                0L, 0L, Map.of(), Map.of());

        JsonObject json = BodyJsonCodec.toJson(state);
        assertEquals(item, json.getAsJsonObject("implants").getAsJsonObject(instId.toString()).get("stored_item"),
                "unknown item types stay preserved as opaque data (Spec 15.1)");
        assertEquals(state, BodyJsonCodec.fromJson(json));

        BodyState stripped = state.withoutStoredItems();
        assertTrue(stripped.implants().get(instId).storedItem().isEmpty());
        assertFalse(BodyJsonCodec.toJson(stripped).getAsJsonObject("implants").getAsJsonObject(instId.toString())
                .has("stored_item"));
    }

    @Test
    void variantsAreStoredEvenIfNoDefinitionKnowsThem() {
        UUID instId = UUID.fromString("55555555-5555-5555-5555-555555555555");
        ImplantInstanceRecord inst = ImplantInstanceRecord.builder(instId, AnatomicaId.parse("cyber:eye"),
                ImplantKind.EXTENSION, "anatomica:torso#a").variant(Optional.of("scavenged")).build();
        BodyState state = BodyState.empty().withImplants(Map.of(instId, inst));
        assertEquals(state, BodyJsonCodec.fromJson(BodyJsonCodec.toJson(state)));
        BodyState plain = BodyState.empty().withImplants(Map.of(instId, inst.toBuilder().variant(Optional.empty()).build()));
        assertFalse(BodyJsonCodec.toJson(plain).toString().contains("variant"), "the field is optional in format v1");
    }
}
