package io.github.danielosipov.anatomica.internal.content;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import io.github.danielosipov.anatomica.core.implant.ImplantCarry;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Codecs for the {@code anatomica:implant_state} component, delegating its format to {@link ImplantCarry}'s JSON.
 */
final class ImplantStateCodecs {
    static final Codec<ImplantCarry> CODEC = Codec.PASSTHROUGH.comapFlatMap(
            dynamic -> {
                JsonElement element = dynamic.convert(JsonOps.INSTANCE).getValue();
                if (!element.isJsonObject()) {
                    return DataResult.error(() -> "Expected object for anatomica:implant_state");
                }
                try {
                    return DataResult.success(ImplantCarry.fromJson(element.getAsJsonObject()));
                } catch (IllegalArgumentException ex) {
                    return DataResult.error(ex::getMessage);
                }
            },
            carry -> new Dynamic<>(JsonOps.INSTANCE, ImplantCarry.toJson(carry)));

    static final StreamCodec<ByteBuf, ImplantCarry> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    private ImplantStateCodecs() {}
}
