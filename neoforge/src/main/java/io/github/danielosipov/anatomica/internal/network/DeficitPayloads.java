package io.github.danielosipov.anatomica.internal.network;

import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client-&gt;server deficit preferences.
 */
public final class DeficitPayloads {
    private DeficitPayloads() {}

    /** The client's {@code auto_main_arm} setting: whether losing a hand swaps the main arm (Spec 9.3). */
    public record AutoMainArm(boolean enabled) implements CustomPacketPayload {
        public static final Type<AutoMainArm> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "auto_main_arm"));
        public static final StreamCodec<ByteBuf, AutoMainArm> STREAM_CODEC =
                ByteBufCodecs.BOOL.map(AutoMainArm::new, AutoMainArm::enabled);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
