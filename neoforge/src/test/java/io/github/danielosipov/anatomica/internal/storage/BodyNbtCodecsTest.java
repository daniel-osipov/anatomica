package io.github.danielosipov.anatomica.internal.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.MaturationRecord;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.BodyJsonCodec;
import io.github.danielosipov.anatomica.internal.network.AnatomicaNetwork.SyncAppearancePayload;
import io.github.danielosipov.anatomica.internal.network.BodyStreamCodecs;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import org.junit.jupiter.api.Test;

class BodyNbtCodecsTest {

    @Test
    void nbtRoundTripJsonEquivalenceAndMigrationViaCoreCodec() {
        UUID donorId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        UUID instId = UUID.fromString("33333333-3333-3333-3333-333333333333");

        BodyState sample = new BodyState(
                BodyState.FORMAT_VERSION,
                Map.of(
                        CoreIds.LEFT_ARM, new PartRecord(
                                CorePartState.NATURAL,
                                new OriginRecord.Player(donorId, Optional.of("jeb_")),
                                Optional.empty(),
                                Map.of(CoreIds.PERMANENT_MARKER, "sacrificed")
                        ),
                        CoreIds.RIGHT_LEG, new PartRecord(
                                CorePartState.MISSING,
                                OriginRecord.SELF,
                                Optional.empty(),
                                Map.of()
                        )
                ),
                Map.of(AnatomicaId.parse("spacemarine:astartes_path"), ""),
                Map.of(instId, new ImplantInstanceRecord(
                        instId,
                        AnatomicaId.parse("spacemarine:secondary_heart"),
                        ImplantKind.EXTENSION,
                        "part:anatomica:torso/slot:core_0",
                        Optional.of(new OriginRecord.Mob(AnatomicaId.parse("minecraft:pig"))),
                        1200L,
                        400L,
                        1500L,
                        42.5,
                        Map.of("growth", new MaturationRecord(100L, 50L, 300L, 2))
                ).withAbilityCooldowns(Map.of(AnatomicaId.parse("spacemarine:overdrive"), 2400L))),
                1200L,
                400L,
                Map.of(AnatomicaId.parse("cyber:energy"), new PoolResourceRecord(88.0, 1205L)),
                Map.of(AnatomicaId.parse("anatomica:no_circulation"), 140)
        );

        // NBT round-trip
        Tag nbt = BodyNbtCodecs.BODY_STATE_CODEC.encodeStart(NbtOps.INSTANCE, sample).getOrThrow();
        BodyState fromNbt = BodyNbtCodecs.BODY_STATE_CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
        assertEquals(sample, fromNbt);

        // Structural JSON equivalence with :core BodyJsonCodec
        JsonElement dfuJson = BodyNbtCodecs.BODY_STATE_CODEC.encodeStart(JsonOps.INSTANCE, sample).getOrThrow();
        JsonElement coreJson = BodyJsonCodec.toJson(sample);
        assertEquals(coreJson, dfuJson);

        // Stepwise version check runs on real NBT saves
        CompoundTag futureNbt = new CompoundTag();
        futureNbt.putInt("format_version", 99);
        assertTrue(BodyNbtCodecs.BODY_STATE_CODEC.parse(NbtOps.INSTANCE, futureNbt).isError(),
                "Expected NBT decode of future format_version to fail via BodyJsonCodec.migrate");

        // Owner BodyState stream round-trip + malformed wire JSON rejection
        ByteBuf stateBuf = Unpooled.buffer();
        BodyStreamCodecs.BODY_STATE_STREAM_CODEC.encode(stateBuf, sample);
        assertEquals(sample, BodyStreamCodecs.BODY_STATE_STREAM_CODEC.decode(stateBuf));

        ByteBuf badJson = Unpooled.buffer();
        ByteBufCodecs.STRING_UTF8.encode(badJson, "{not-valid-json");
        assertThrows(IllegalArgumentException.class,
                () -> BodyStreamCodecs.BODY_STATE_STREAM_CODEC.decode(badJson));
    }

    @Test
    void syncAppearancePayloadStreamCodecExcludesInternalOrgansMarkersAndImplants() {
        UUID instId = UUID.randomUUID();
        BodyState secretBody = new BodyState(
                BodyState.FORMAT_VERSION,
                Map.of(
                        CoreIds.LEFT_ARM, new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), Map.of()),
                        CoreIds.HEART, new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), Map.of())
                ),
                Map.of(AnatomicaId.parse("secret_mod:hidden_marker"), "secret_payload"),
                Map.of(instId, new ImplantInstanceRecord(
                        instId, AnatomicaId.parse("secret_mod:secret_organ"), ImplantKind.EXTENSION,
                        "part:anatomica:torso/slot:0", Optional.empty(), 10L, 10L, 0L, 0.0, Map.of())),
                10L,
                10L,
                Map.of(),
                Map.of()
        );

        BodyAppearance appearance = BodyEvaluator
                .evaluate(secretBody, AnatomicaDataPack.builtInDefault().schema(), UUID.randomUUID(), Set.of())
                .appearance();

        SyncAppearancePayload payload = new SyncAppearancePayload(42, appearance);
        ByteBuf buf = Unpooled.buffer();
        SyncAppearancePayload.STREAM_CODEC.encode(buf, payload);

        byte[] rawBytes = new byte[buf.readableBytes()];
        buf.getBytes(buf.readerIndex(), rawBytes);
        String wireText = new String(rawBytes, StandardCharsets.UTF_8);

        assertFalse(wireText.contains("heart"), "Appearance wire bytes must not include internal organ IDs");
        assertFalse(wireText.contains("hidden_marker"), "Appearance wire bytes must not include markers");
        assertFalse(wireText.contains("secret_organ"), "Appearance wire bytes must not include internal implants");
        assertTrue(wireText.contains("left_arm"), "Appearance wire bytes should include visible limb");

        SyncAppearancePayload decoded = SyncAppearancePayload.STREAM_CODEC.decode(buf);
        assertEquals(42, decoded.entityId());
        assertEquals(appearance, decoded.appearance());
    }

    @Test
    void streamCodecsRejectOversizedNegativeCountsAndInvalidEnumOrdinals() {
        ByteBuf oversized = Unpooled.buffer();
        ByteBufCodecs.VAR_INT.encode(oversized, 1_000_000_000);
        assertThrows(IllegalArgumentException.class,
                () -> BodyStreamCodecs.BODY_APPEARANCE_STREAM_CODEC.decode(oversized));

        ByteBuf negative = Unpooled.buffer();
        ByteBufCodecs.VAR_INT.encode(negative, -1);
        assertThrows(IllegalArgumentException.class,
                () -> BodyStreamCodecs.BODY_APPEARANCE_STREAM_CODEC.decode(negative));

        ByteBuf badEnum = Unpooled.buffer();
        ByteBufCodecs.VAR_INT.encode(badEnum, 1);
        ByteBufCodecs.STRING_UTF8.encode(badEnum, "anatomica:left_arm");
        ByteBufCodecs.VAR_INT.encode(badEnum, 99);
        assertThrows(IllegalArgumentException.class,
                () -> BodyStreamCodecs.BODY_APPEARANCE_STREAM_CODEC.decode(badEnum));
    }

    /** NBT has no booleans: a saved {@code true} comes back as the number 1. */
    @Test
    void togglesSurviveNbt() {
        BodyState sample = bodyWithToggles(Map.of(
                AnatomicaId.parse("cyber:cloak"), true,
                AnatomicaId.parse("cyber:lamp"), false));

        Tag nbt = BodyNbtCodecs.BODY_STATE_CODEC.encodeStart(NbtOps.INSTANCE, sample).getOrThrow();
        assertEquals(sample, BodyNbtCodecs.BODY_STATE_CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow());
    }

    /** A throwing encoder closes the connection, on every login again. */
    @Test
    void aBodyTooLargeForTheWireDoesNotFailTheEncoder() {
        Map<AnatomicaId, Boolean> toggles = new HashMap<>();
        for (int i = 0; i < 20_000; i++) {
            toggles.put(AnatomicaId.parse("cyber:ability_" + i), true);
        }
        ByteBuf buf = Unpooled.buffer();
        BodyStreamCodecs.BODY_STATE_STREAM_CODEC.encode(buf, bodyWithToggles(toggles));
        assertEquals(BodyState.empty(), BodyStreamCodecs.BODY_STATE_STREAM_CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    private static BodyState bodyWithToggles(Map<AnatomicaId, Boolean> toggles) {
        UUID id = UUID.fromString("44444444-4444-4444-4444-444444444444");
        ImplantInstanceRecord inst = ImplantInstanceRecord.builder(id, AnatomicaId.parse("cyber:rig"),
                ImplantKind.EXTENSION, "part:anatomica:torso/slot:core_0").toggles(toggles).build();
        return new BodyState(BodyState.FORMAT_VERSION, Map.of(), Map.of(), Map.of(id, inst), 0L, 0L, Map.of(), Map.of());
    }
}
