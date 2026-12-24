package io.github.danielosipov.anatomica.internal.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.body.BodySide;
import io.github.danielosipov.anatomica.core.body.RenderBone;
import io.github.danielosipov.anatomica.core.body.VisibleImplantAppearance;
import io.github.danielosipov.anatomica.core.condition.ConditionParser;
import io.github.danielosipov.anatomica.core.condition.ConditionTypeRegistry;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import io.github.danielosipov.anatomica.core.data.ImplantJsonLoader;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BodyStreamCodecsVisualTest {
    private static final BodySchema SCHEMA = AnatomicaDataPack.builtInDefault().schema();

    @Test
    void appearanceWithVisibleImplantsRoundTrips() {
        BodyAppearance appearance = new BodyAppearance(BodyAppearance.naturalDefault(SCHEMA).visibleParts(), false,
                List.of(new VisibleImplantAppearance(AnatomicaId.parse("ex:blade"), Optional.of("military"), CoreIds.RIGHT_ARM,
                                Optional.of("forearm"), BodySide.RIGHT, true),
                        new VisibleImplantAppearance(AnatomicaId.parse("ex:eye"), Optional.empty(), CoreIds.LEFT_EYE,
                                Optional.empty(), BodySide.LEFT, false)));
        assertRoundTrips(appearance);
        assertRoundTrips(new BodyAppearance(appearance.visibleParts(), true, appearance.visibleImplants(), false, false));
        assertRoundTrips(new BodyAppearance(appearance.visibleParts(), false, appearance.visibleImplants(), true, false));
    }

    private static void assertRoundTrips(BodyAppearance appearance) {
        ByteBuf buf = Unpooled.buffer();
        BodyStreamCodecs.BODY_APPEARANCE_STREAM_CODEC.encode(buf, appearance);
        assertEquals(appearance, BodyStreamCodecs.BODY_APPEARANCE_STREAM_CODEC.decode(buf));
    }

    @Test
    void schemaRenderBonesAndImplantVisualsSurviveTheClientProjection() {
        AnatomicaId armId = AnatomicaId.parse("ex:cyber_arm");
        NamedJson arm = new NamedJson("ex:cyber_arm", JsonParser.parseString("""
                { "kind": "replacement", "targets": ["anatomica:right_arm"],
                  "visual": { "texture": "ex:textures/entity/arm.png", "arm_model": "wide", "outer_layer": false,
                    "cuboids": { "plate": { "from": [-3, -2, -2.5], "size": [4, 5, 5], "uv": [8, 4],
                      "texture": "ex:textures/entity/plate.png", "texture_size": [32, 16],
                      "pivot": [0, 1, 0], "rotation": [0, 0, 22.5], "inflate": 0.1 } } } }""").getAsJsonObject());
        ImplantDefinition def = ImplantJsonLoader.load(Map.of(armId, arm), List.of(), SCHEMA, Set.of(),
                new ConditionParser(ConditionTypeRegistry.builtIns()), e -> {
                    throw new AssertionError(e);
                }).implants().get(armId);

        AnatomicaDataPack pack = AnatomicaDataPack.builtInDefault().with(DatapackSections.IMPLANTS, Map.of(armId, def));
        ByteBuf buf = Unpooled.buffer();
        BodyStreamCodecs.DATAPACK_STREAM_CODEC.encode(buf, pack);
        AnatomicaDataPack decoded = BodyStreamCodecs.DATAPACK_STREAM_CODEC.decode(buf);

        BodySchema decodedSchema = decoded.schema();
        assertEquals(RenderBone.HEAD, decodedSchema.part(CoreIds.LEFT_EYE).orElseThrow().renderBone());
        assertEquals(SCHEMA.part(CoreIds.LEFT_EYE).orElseThrow().guiMarker(),
                decodedSchema.part(CoreIds.LEFT_EYE).orElseThrow().guiMarker());
        assertEquals(SCHEMA.parts(), decodedSchema.parts());
        assertEquals(def.visual(), decoded.implant(armId).orElseThrow().visual());
    }
}
