package io.github.danielosipov.anatomica.core.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.M3Fixtures;
import io.github.danielosipov.anatomica.core.TestFixtures;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ClientDataPack;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.data.SightConfig;
import io.github.danielosipov.anatomica.core.deficit.DeficitConsequence.Side;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import io.github.danielosipov.anatomica.core.runtime.InactiveMath;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SightCoverTest {
    private static final AnatomicaId LID = AnatomicaId.of("ex", "lid");
    private static final AnatomicaId VISOR = AnatomicaId.of("ex", "visor");
    private static final AnatomicaId SHUTTER = AnatomicaId.of("ex", "shutter");
    private static final UUID OWNER = new UUID(0L, 1L);
    private static final UUID A = new UUID(0L, 10L);
    private static final UUID B = new UUID(0L, 11L);

    /** A lid replaces an eye and covers its own side; a visor sits on the torso, which has no side. */
    private static AnatomicaDataPack pack(String visorSide) {
        return M3Fixtures.packWith(Map.of(
                LID, TestFixtures.named("ex:lid", """
                        {"kind":"replacement","targets":["anatomica:left_eye","anatomica:right_eye"],"effects":{
                          "dark":{"type":"anatomica:cover_sight","coverage":0.4,"soft_edge":0.1}}}"""),
                VISOR, TestFixtures.named("ex:visor", """
                        {"kind":"extension","slot_categories":["ex:torso_mount"],"effects":{
                          "dark":{"type":"anatomica:cover_sight","side":"%s"},
                          "shutter":{"type":"anatomica:active_ability","mode":"toggle","controls":["dark"]}}}"""
                        .formatted(visorSide))), Map.of());
    }

    private static BodyState with(ImplantInstanceRecord... implants) {
        Map<UUID, ImplantInstanceRecord> out = new LinkedHashMap<>();
        for (ImplantInstanceRecord inst : implants) {
            out.put(inst.instanceId(), inst);
        }
        Map<AnatomicaId, PartRecord> parts = new LinkedHashMap<>();
        for (ImplantInstanceRecord inst : implants) {
            if (inst.kind() == ImplantKind.REPLACEMENT) {
                parts.put(AnatomicaId.parse(inst.slotAddress()), new PartRecord(CorePartState.REPLACED, OriginRecord.SELF,
                        Optional.of(inst.instanceId()), Map.of()));
            }
        }
        return BodyState.empty().withImplants(out).withParts(parts);
    }

    private static ImplantInstanceRecord lid(UUID id, String eye) {
        return ImplantInstanceRecord.builder(id, LID, ImplantKind.REPLACEMENT, "anatomica:" + eye).build();
    }

    private static ImplantInstanceRecord visor() {
        return ImplantInstanceRecord.builder(B, VISOR, ImplantKind.EXTENSION, "anatomica:torso#a").build();
    }

    private static SightCover cover(AnatomicaDataPack pack, BodyState state) {
        return SightCover.of(pack, state.implants(), BodyEvaluator.evaluate(state, pack, OWNER));
    }

    @Test
    void aCoverIsOnTheSideOfItsHost() {
        SightCover left = cover(pack("host"), with(lid(A, "left_eye")));
        assertEquals(Optional.of(new SightConfig(0.4, 0.1)), left.left());
        assertEquals(Optional.empty(), left.right());
        assertFalse(left.isBlind());
        assertTrue(cover(pack("host"), with(lid(A, "left_eye"), lid(B, "right_eye"))).isBlind());
        assertEquals(SightCover.NONE, cover(pack("host"), with(visor())), "The torso has no side");
    }

    @Test
    void aCoverCanNameItsSideAndDefaultsToTheSightConfig() {
        AnatomicaDataPack pack = pack("right");
        SightConfig config = pack.model(ModelSections.SIGHT);
        assertEquals(new SightCover(Optional.empty(), Optional.of(config)), cover(pack, with(visor())));
        assertEquals(new SightCover(Optional.of(config), Optional.of(config)), cover(pack("both"), with(visor())));
        assertTrue(cover(pack, with(lid(A, "left_eye"), visor())).isBlind(), "Different implants add up");
    }

    @Test
    void inactiveImplantsAndSwitchedOffTogglesCoverNothing() {
        AnatomicaDataPack pack = pack("both");
        assertEquals(SightCover.NONE, cover(pack, InactiveMath.disable(with(visor()), B, 0L, 10L)));
        assertEquals(SightCover.NONE, cover(pack, Toggles.set(with(visor()), B, SHUTTER, false)));
    }

    @Test
    void lostSightCountsLikeACover() {
        SightConfig config = new SightConfig(0.5, 0.0);
        SightCover covered = cover(pack("host"), with(lid(A, "left_eye")));
        SightCover both = covered.withLost(Set.of(Side.RIGHT), config);
        assertTrue(both.isBlind());
        assertEquals(Optional.of(config), both.right());
        assertEquals(new SightCover(Optional.of(new SightConfig(0.5, 0.1)), Optional.empty()),
                covered.withLost(Set.of(Side.LEFT), config), "The wider one of each");
        assertEquals(SightCover.NONE, SightCover.NONE.withLost(Set.of(), config));
    }

    @Test
    void aClientComputesTheSameCover() {
        AnatomicaDataPack pack = pack("both");
        AnatomicaDataPack client = ClientDataPack.fromEntries(ClientDataPack.entries(pack), w -> {
            throw new AssertionError(w);
        });
        assertEquals(cover(pack, with(visor())), cover(client, with(visor())));
    }

    @Test
    void badBlocksAreRejected() {
        for (String fields : new String[] {"\"side\":\"up\"", "\"coverage\":0", "\"soft_edge\":2",
                "\"requirements\":{\"predicates\":\"a:b\"}"}) {
            String json = "{\"c\":{\"type\":\"anatomica:cover_sight\"," + fields + "}}";
            assertThrows(DataValidationException.class, () -> new EffectParser(EffectTypeRegistry.builtIns(),
                    EffectParser.Options.ACCEPT_ALL, Set.of(), w -> { }).parseImplantEffects("f.json", LID,
                    JsonParser.parseString(json).getAsJsonObject()), fields);
        }
    }
}
