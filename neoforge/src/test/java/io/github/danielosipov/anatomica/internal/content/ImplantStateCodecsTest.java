package io.github.danielosipov.anatomica.internal.content;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.implant.ImplantCarry;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.Map;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

class ImplantStateCodecsTest {

    @Test
    void togglesSurviveNbtAndTheWire() {
        ImplantCarry carry = new ImplantCarry(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(
                AnatomicaId.parse("cyber:cloak"), true,
                AnatomicaId.parse("cyber:lamp"), false));

        Tag nbt = ImplantStateCodecs.CODEC.encodeStart(NbtOps.INSTANCE, carry).getOrThrow();
        assertEquals(carry, ImplantStateCodecs.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow());

        ByteBuf buf = Unpooled.buffer();
        ImplantStateCodecs.STREAM_CODEC.encode(buf, carry);
        assertEquals(carry, ImplantStateCodecs.STREAM_CODEC.decode(buf));
    }
}
