package io.github.danielosipov.anatomica.internal.storage;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.data.BodyJsonCodec;

/**
 * Thin Mojang DFU {@link Codec} adapter delegating persistence and stepwise migration to {@link BodyJsonCodec}.
 */
public final class BodyNbtCodecs {

    private BodyNbtCodecs() {}

    public static final Codec<BodyState> BODY_STATE_CODEC = Codec.PASSTHROUGH.comapFlatMap(
            dynamic -> {
                JsonElement element = dynamic.convert(JsonOps.INSTANCE).getValue();
                if (!element.isJsonObject()) {
                    return DataResult.error(() -> "Expected object for Anatomica BodyState");
                }
                try {
                    return DataResult.success(BodyJsonCodec.fromJson(element.getAsJsonObject()));
                } catch (RuntimeException ex) {
                    return DataResult.error(ex::getMessage);
                }
            },
            state -> new Dynamic<>(JsonOps.INSTANCE, BodyJsonCodec.toJson(state))
    );
}
