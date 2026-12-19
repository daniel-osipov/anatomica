package io.github.danielosipov.anatomica.internal.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OriginCodecsTest {

    @Test
    void roundTripsPlayerOrigin() {
        PartOrigin origin = new PartOrigin.PlayerOrigin(UUID.randomUUID(), Optional.of("Alex"));
        var json = OriginCodecs.CODEC.encodeStart(JsonOps.INSTANCE, origin).getOrThrow();
        assertEquals(origin, OriginCodecs.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
    }

    @Test
    void unknownOriginTypeIsADecodeErrorNotAnException() {
        DataResult<PartOrigin> result = OriginCodecs.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("{\"type\":\"future_kind\"}"));

        assertTrue(result.error().isPresent(), "Unknown origin types must fail softly");
        assertTrue(result.error().get().message().contains("future_kind"), result.error().get().message());
    }
}
