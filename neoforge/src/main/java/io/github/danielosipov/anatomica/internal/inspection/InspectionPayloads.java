package io.github.danielosipov.anatomica.internal.inspection;

import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.network.BodyStreamCodecs;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Inspection wire format: the server streams a target's full body to one viewer; the viewer may release it.
 */
public final class InspectionPayloads {
    private InspectionPayloads() {}

    static final StreamCodec<RegistryFriendlyByteBuf, ValidationMessage> MESSAGE_STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ValidationMessage decode(RegistryFriendlyByteBuf buf) {
            ValidationMessage.Severity[] severities = ValidationMessage.Severity.values();
            int ordinal = ByteBufCodecs.VAR_INT.decode(buf);
            if (ordinal < 0 || ordinal >= severities.length) {
                throw new IllegalArgumentException("Unknown validation severity " + ordinal);
            }
            return new ValidationMessage(severities[ordinal], ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ARGS_STREAM_CODEC.decode(buf),
                    ComponentSerialization.STREAM_CODEC.decode(buf));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, ValidationMessage value) {
            ByteBufCodecs.VAR_INT.encode(buf, value.severity().ordinal());
            ByteBufCodecs.STRING_UTF8.encode(buf, value.code());
            ByteBufCodecs.VAR_INT.encode(buf, value.stepIndex());
            ARGS_STREAM_CODEC.encode(buf, value.args());
            ComponentSerialization.STREAM_CODEC.encode(buf, value.text());
        }
    };
    private static final StreamCodec<ByteBuf, List<String>> ARGS_STREAM_CODEC =
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list());

    /**
     * Server to viewer: the inspected body and validation messages, or an empty state when the inspection closed.
     */
    public record SyncInspected(int entityId, Optional<BodyState> state, List<ValidationMessage> messages)
            implements CustomPacketPayload {
        public static final Type<SyncInspected> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "sync_inspected"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncInspected> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SyncInspected::entityId,
                ByteBufCodecs.optional(BodyStreamCodecs.BODY_STATE_STREAM_CODEC), SyncInspected::state,
                MESSAGE_STREAM_CODEC.apply(ByteBufCodecs.list()), SyncInspected::messages,
                SyncInspected::new);

        public SyncInspected {
            messages = List.copyOf(messages);
        }

        static SyncInspected closed(int entityId) {
            return new SyncInspected(entityId, Optional.empty(), List.of());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Viewer to server: the viewer no longer needs its inspection of {@code entityId}. */
    public record Release(int entityId) implements CustomPacketPayload {
        public static final Type<Release> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "release_inspection"));
        public static final StreamCodec<ByteBuf, Release> STREAM_CODEC =
                ByteBufCodecs.VAR_INT.map(Release::new, Release::entityId);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
