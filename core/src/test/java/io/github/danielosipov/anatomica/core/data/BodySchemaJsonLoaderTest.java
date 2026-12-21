package io.github.danielosipov.anatomica.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.body.BodySide;
import io.github.danielosipov.anatomica.core.body.HitboxConfig;
import io.github.danielosipov.anatomica.core.body.HoppingConfig;
import io.github.danielosipov.anatomica.core.body.PartKind;
import io.github.danielosipov.anatomica.core.body.RenderBone;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.picking.Box;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BodySchemaJsonLoaderTest {

    private static JsonObject obj(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    @Test
    void loadsDefaultBodyFunctionsAndAppliesComposablePatches() {
        Map<AnatomicaId, NamedJson> functions = new LinkedHashMap<>();
        functions.put(CoreIds.CIRCULATION, new NamedJson("circulation.json", obj("{\"schema_version\":1}")));
        functions.put(CoreIds.LEFT_HAND, new NamedJson("left_hand.json", obj("{\"schema_version\":1}")));
        functions.put(AnatomicaId.parse("custom:tail_balance"), new NamedJson("tail_balance.json", obj("{\"schema_version\":1}")));

        NamedJson baseBody = new NamedJson("body/default.json", obj("""
                {
                  "schema_version": 1,
                  "_source": "Spec 4.2",
                  "parts": {
                    "anatomica:left_arm": {
                      "kind": "limb",
                      "side": "left",
                      "removable": true,
                      "replaceable": true,
                      "visible": true,
                      "default_functions": ["anatomica:left_hand"]
                    },
                    "anatomica:heart": {
                      "kind": "organ",
                      "side": "none",
                      "removable": true,
                      "replaceable": true,
                      "visible": false,
                      "default_functions": ["anatomica:circulation"]
                    },
                    "anatomica:temp_part": {
                      "kind": "organ",
                      "side": "none",
                      "removable": true,
                      "replaceable": false,
                      "visible": false,
                      "default_functions": []
                    }
                  }
                }
                """));

        NamedJson patch1 = new NamedJson("body_patches/add_tail.json", obj("""
                {
                  "parts": {
                    "anatomica:temp_part": null,
                    "custom:tail": {
                      "kind": "limb",
                      "side": "none",
                      "removable": true,
                      "replaceable": true,
                      "visible": true,
                      "default_functions": ["custom:tail_balance"]
                    },
                    "anatomica:left_arm": {
                      "default_functions": { "$add": ["custom:tail_balance"] }
                    }
                  }
                }
                """));

        BodySchema schema = BodySchemaJsonLoader.loadBodySchema(functions, baseBody, List.of(patch1));

        assertTrue(schema.functions().containsKey(CoreIds.CIRCULATION));
        assertFalse(schema.parts().containsKey(AnatomicaId.parse("anatomica:temp_part")));
        assertEquals(PartKind.LIMB, schema.part(CoreIds.LEFT_ARM).orElseThrow().kind());
        assertEquals(BodySide.LEFT, schema.part(CoreIds.LEFT_ARM).orElseThrow().side());
        assertEquals(
                Set.of(CoreIds.LEFT_HAND, AnatomicaId.parse("custom:tail_balance")),
                schema.part(CoreIds.LEFT_ARM).orElseThrow().defaultFunctions()
        );
        assertTrue(schema.part(AnatomicaId.parse("custom:tail")).isPresent());
    }

    @Test
    void loadsHitboxAndHoppingConfigsAndFallsBackToStandingPose() {
        HitboxConfig hitbox = BodySchemaJsonLoader.parseHitboxConfig("model/hitbox.json", obj("""
                {
                  "schema_version": 1,
                  "_assumption": "playtested",
                  "legless": {
                    "model_y_offset": -0.6875,
                    "mob_height_factor": 0.625,
                    "poses": {
                      "standing": { "width": 0.6, "height": 1.125, "eye_height": 0.95 },
                      "crouching": { "width": 0.6, "height": 0.88, "eye_height": 0.72 }
                    }
                  }
                }
                """));

        assertEquals(-0.6875f, hitbox.leglessModelYOffset(), 1e-5f);
        assertEquals(0.88f, hitbox.dimensionsForPose("crouching").height(), 1e-5f);
        assertEquals(1.125f, hitbox.dimensionsForPose("unknown_pose").height(), 1e-5f);
        assertEquals(0.625f, hitbox.mobHeightFactor(), 1e-5f);

        HoppingConfig hopping = BodySchemaJsonLoader.parseHoppingConfig("model/hopping.json", obj("""
                {
                  "schema_version": 1,
                  "one_leg_missing": { "movement_speed_multiplier": -0.35, "allow_sprint": false },
                  "both_legs_missing": {
                    "movement_speed_multiplier": -0.65,
                    "jump_strength_multiplier": -0.35,
                    "hop_forward_impulse": 0.22,
                    "allow_sprint": false
                  }
                }
                """));

        assertEquals(-0.35, hopping.oneLegMissing().movementSpeedMultiplier(), 1e-6);
        assertFalse(hopping.oneLegMissing().allowSprint());
        assertEquals(-0.65, hopping.bothLegsMissing().movementSpeedMultiplier(), 1e-6);
        assertEquals(0.22, hopping.bothLegsMissing().hopForwardImpulse(), 1e-6);
    }

    @Test
    void renderBoneIsParsedDefaultsToNoneAndBuiltInPartsMapToModelBones() {
        NamedJson body = new NamedJson("body/default.json", obj("""
                {
                  "schema_version": 1,
                  "parts": {
                    "anatomica:torso": {
                      "kind": "region", "side": "none", "removable": false, "replaceable": false,
                      "render_bone": "body"
                    },
                    "custom:aura": { "kind": "system", "side": "none", "removable": false, "replaceable": true }
                  }
                }
                """));
        BodySchema schema = BodySchemaJsonLoader.loadBodySchema(new LinkedHashMap<>(), body, List.of());
        assertEquals(RenderBone.BODY, schema.part(CoreIds.TORSO).orElseThrow().renderBone());
        assertEquals(RenderBone.NONE, schema.part(AnatomicaId.parse("custom:aura")).orElseThrow().renderBone());

        BodySchema builtIn = AnatomicaDataPack.builtInDefault().schema();
        assertEquals(RenderBone.LEFT_ARM, builtIn.part(CoreIds.LEFT_ARM).orElseThrow().renderBone());
        assertEquals(RenderBone.RIGHT_LEG, builtIn.part(CoreIds.RIGHT_LEG).orElseThrow().renderBone());
        assertEquals(RenderBone.HEAD, builtIn.part(CoreIds.LEFT_EYE).orElseThrow().renderBone());
        assertEquals(RenderBone.BODY, builtIn.part(CoreIds.HEART).orElseThrow().renderBone());
        assertEquals(RenderBone.BODY, builtIn.part(CoreIds.TORSO).orElseThrow().renderBone());

        NamedJson bad = new NamedJson("body/default.json", obj("""
                { "schema_version": 1, "parts": { "anatomica:torso": {
                  "kind": "region", "side": "none", "removable": false, "replaceable": false, "render_bone": "tail" } } }
                """));
        DataValidationException ex = assertThrows(DataValidationException.class,
                () -> BodySchemaJsonLoader.loadBodySchema(new LinkedHashMap<>(), bad, List.of()));
        assertTrue(ex.getMessage().contains("render_bone"), ex.getMessage());
    }

    @Test
    void guiMarkerIsParsedAsABoxOnItsRenderBoneAndBuiltInEyesAndEarsHaveOne() {
        NamedJson body = new NamedJson("body/default.json", obj("""
                {
                  "schema_version": 1,
                  "parts": {
                    "anatomica:left_eye": {
                      "kind": "organ", "side": "left", "removable": true, "replaceable": true, "render_bone": "head",
                      "gui_marker": { "from": [1, -4, -4.5], "size": [2, 1, 1] }
                    },
                    "anatomica:heart": { "kind": "organ", "side": "none", "removable": true, "replaceable": true }
                  }
                }
                """));
        BodySchema schema = BodySchemaJsonLoader.loadBodySchema(new LinkedHashMap<>(), body, List.of());
        assertEquals(Optional.of(new Box(1, -4, -4.5, 3, -3, -3.5)),
                schema.part(CoreIds.LEFT_EYE).orElseThrow().guiMarker());
        assertEquals(Optional.empty(), schema.part(CoreIds.HEART).orElseThrow().guiMarker());

        BodySchema builtIn = AnatomicaDataPack.builtInDefault().schema();
        for (AnatomicaId part : List.of(CoreIds.LEFT_EYE, CoreIds.RIGHT_EYE, CoreIds.LEFT_EAR, CoreIds.RIGHT_EAR)) {
            assertTrue(builtIn.part(part).orElseThrow().guiMarker().isPresent(), part.toString());
        }
        assertEquals(Optional.empty(), builtIn.part(CoreIds.LEFT_ARM).orElseThrow().guiMarker());
    }

    @Test
    void guiMarkerRejectsBadSizeAndPartsWithoutARenderBone() {
        DataValidationException size = assertThrows(DataValidationException.class, () -> loadSingle("""
                "kind": "organ", "side": "left", "removable": true, "replaceable": true, "render_bone": "head",
                "gui_marker": { "from": [1, -4, -4.5], "size": [0, 1, 1] }
                """));
        assertTrue(size.getMessage().contains("gui_marker.size"), size.getMessage());

        DataValidationException malformed = assertThrows(DataValidationException.class, () -> loadSingle("""
                "kind": "organ", "side": "left", "removable": true, "replaceable": true, "render_bone": "head",
                "gui_marker": { "from": [1, -4], "size": [2, 1, 1] }
                """));
        assertTrue(malformed.getMessage().contains("gui_marker.from"), malformed.getMessage());

        DataValidationException noBone = assertThrows(DataValidationException.class, () -> loadSingle("""
                "kind": "organ", "side": "left", "removable": true, "replaceable": true,
                "gui_marker": { "from": [1, -4, -4.5], "size": [2, 1, 1] }
                """));
        assertTrue(noBone.getMessage().contains("gui_marker"), noBone.getMessage());
        assertTrue(noBone.getMessage().contains("render_bone"), noBone.getMessage());
    }

    private static BodySchema loadSingle(String partFields) {
        NamedJson body = new NamedJson("body/default.json", obj("""
                { "schema_version": 1, "parts": { "anatomica:left_eye": { %s } } }
                """.formatted(partFields)));
        return BodySchemaJsonLoader.loadBodySchema(new LinkedHashMap<>(), body, List.of());
    }

    @Test
    void rejectsSlotIdsThatCannotFormASlotAddress() {
        Map<AnatomicaId, NamedJson> functions = new LinkedHashMap<>();
        NamedJson body = new NamedJson("body/default.json", obj("""
                {
                  "schema_version": 1,
                  "parts": {
                    "anatomica:torso": {
                      "kind": "region", "side": "none", "removable": false, "replaceable": false,
                      "visible": false, "default_functions": [], "slots": { "Bay A": {} }
                    }
                  }
                }
                """));

        DataValidationException ex = assertThrows(DataValidationException.class,
                () -> BodySchemaJsonLoader.loadBodySchema(functions, body, List.of()));

        assertTrue(ex.getMessage().contains("body/default.json"), ex.getMessage());
        assertTrue(ex.getMessage().contains("slots"), ex.getMessage());
    }

    @Test
    void throwsClearValidationErrorNamingFileAndField() {
        DataValidationException ex = assertThrows(
                DataValidationException.class,
                () -> BodySchemaJsonLoader.parseHitboxConfig("model/hitbox.json", obj("""
                        {
                          "schema_version": 1,
                          "legless": {
                            "model_y_offset": -0.6875,
                            "mob_height_factor": 0.625,
                            "poses": {
                              "standing": { "width": 0.6, "height": -1.0, "eye_height": 0.95 }
                            }
                          }
                        }
                        """))
        );

        assertTrue(ex.getMessage().contains("model/hitbox.json"));
        assertTrue(ex.getMessage().contains("height"));
    }

    @Test
    void rejectsNonFiniteNumbersInHitboxAndHoppingConfigs() {
        assertThrows(DataValidationException.class, () -> BodySchemaJsonLoader.parseHoppingConfig("model/hopping.json", obj("""
                {
                  "schema_version": 1,
                  "one_leg_missing": { "movement_speed_multiplier": -0.35, "allow_sprint": false },
                  "both_legs_missing": {
                    "movement_speed_multiplier": -0.65,
                    "jump_strength_multiplier": -0.35,
                    "hop_forward_impulse": NaN,
                    "allow_sprint": false
                  }
                }
                """)));

        assertThrows(DataValidationException.class, () -> BodySchemaJsonLoader.parseHoppingConfig("model/hopping.json", obj("""
                {
                  "schema_version": 1,
                  "one_leg_missing": { "movement_speed_multiplier": 1e309, "allow_sprint": false },
                  "both_legs_missing": {
                    "movement_speed_multiplier": -0.65,
                    "jump_strength_multiplier": -0.35,
                    "hop_forward_impulse": 0.22,
                    "allow_sprint": false
                  }
                }
                """)));

        JsonObject nanOffset = obj("""
                {
                  "schema_version": 1,
                  "legless": {
                    "model_y_offset": 0.0,
                    "mob_height_factor": 0.625,
                    "poses": {
                      "standing": { "width": 0.6, "height": 1.125, "eye_height": 0.95 }
                    }
                  }
                }
                """);
        nanOffset.getAsJsonObject("legless").addProperty("model_y_offset", Double.NaN);
        assertThrows(DataValidationException.class,
                () -> BodySchemaJsonLoader.parseHitboxConfig("model/hitbox.json", nanOffset));

        assertThrows(IllegalArgumentException.class,
                () -> new HitboxConfig.PoseDimensions(Float.NaN, 1.0F, 0.5F));
        assertThrows(IllegalArgumentException.class,
                () -> new HitboxConfig(Float.POSITIVE_INFINITY, 0.625F,
                        Map.of("standing", new HitboxConfig.PoseDimensions(0.6F, 1.125F, 0.95F))));
    }

    @Test
    void mobHeightFactorMustShrink() {
        for (String factor : List.of("0", "-0.5", "1.5")) {
            DataValidationException ex = assertThrows(DataValidationException.class,
                    () -> BodySchemaJsonLoader.parseHitboxConfig("model/hitbox.json", obj("""
                            {
                              "legless": {
                                "model_y_offset": -0.6875,
                                "mob_height_factor": %s,
                                "poses": { "standing": { "width": 0.6, "height": 1.125, "eye_height": 0.95 } }
                              }
                            }
                            """.formatted(factor))), factor);
            assertTrue(ex.getMessage().contains("legless.mob_height_factor"), ex.getMessage());
        }
    }

    @Test
    void aSlotCanBeOnAnotherSideThanItsPart() {
        JsonObject source = obj("""
                {"functions": {}, "body": {"schema_version": 1, "parts": {
                  "anatomica:head": {"kind": "region", "removable": false, "replaceable": false, "slots": {
                    "zeta": {"side": "left"}, "alpha": {"side": "right"}, "mid": {}, "beta": {}}},
                  "anatomica:left_arm": {"kind": "limb", "side": "left", "removable": true, "replaceable": true,
                    "slots": {"wrist": {}}}}}}""");
        BodySchema schema = BodySchemaJsonLoader.fromSource("test", source);
        var head = schema.part(AnatomicaId.parse("anatomica:head")).orElseThrow();
        var arm = schema.part(CoreIds.LEFT_ARM).orElseThrow();

        assertEquals(BodySide.LEFT, head.sideOf(Optional.of("zeta")));
        assertEquals(BodySide.RIGHT, head.sideOf(Optional.of("alpha")));
        assertEquals(BodySide.NONE, head.sideOf(Optional.of("mid")));
        assertEquals(BodySide.LEFT, arm.sideOf(Optional.of("wrist")), "a slot is on the side of its part");
        assertEquals(BodySide.LEFT, arm.sideOf(Optional.of("from_an_implant")));
        assertEquals(BodySide.LEFT, arm.sideOf(Optional.empty()), "a replacement");
        assertEquals(List.of("zeta", "alpha", "mid", "beta"), List.copyOf(head.slots().keySet()), "slots keep their order");
    }

    @Test
    void hitboxSizesMustFitAFloat() {
        String json = """
                {"legless": {"model_y_offset": %s, "mob_height_factor": 0.5,
                 "poses": {"standing": {"width": %s, "height": 1, "eye_height": 1}}}}
                """;
        assertHitboxError(json.formatted("0", "1e300"), "legless.poses.standing.width");
        assertHitboxError(json.formatted("0", "1e-300"), "legless.poses.standing.width");
        assertHitboxError(json.formatted("1e300", "1"), "legless.model_y_offset");
    }

    private static void assertHitboxError(String json, String field) {
        DataValidationException ex = assertThrows(DataValidationException.class,
                () -> BodySchemaJsonLoader.parseHitboxConfig("model/hitbox.json", obj(json)));
        assertTrue(ex.getMessage().contains("'" + field + "'"), ex.getMessage());
    }
}
