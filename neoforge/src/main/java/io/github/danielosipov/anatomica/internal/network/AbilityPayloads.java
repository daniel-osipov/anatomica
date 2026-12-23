package io.github.danielosipov.anatomica.internal.network;

import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client-&gt;server ability input (Spikes 9, 19). The server re-validates everything; these only carry intent.
 */
public final class AbilityPayloads {
    /** Longest accepted {@link Hotkey} name on the wire. */
    private static final int MAX_HOTKEY_LENGTH = 64;

    private AbilityPayloads() {}

    /** Inputs a client may report; double sneak is detected server-side only. */
    public enum Trigger { MID_AIR_JUMP, ATTACK }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, path);
    }

    /**
     * An ability was triggered by its hotkey or from the radial menu.
     *
     * @param held whether a key is down for it, so that a {@link Release} follows
     */
    public record Activate(UUID instanceId, ResourceLocation abilityId, boolean held) implements CustomPacketPayload {
        public static final Type<Activate> TYPE = new Type<>(id("ability_activate"));
        public static final StreamCodec<ByteBuf, Activate> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Activate::instanceId,
                ResourceLocation.STREAM_CODEC, Activate::abilityId,
                ByteBufCodecs.BOOL, Activate::held,
                Activate::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** A mod's key was pressed: activate {@code abilityId} on the first implant that is ready. */
    public record ActivateKey(ResourceLocation abilityId) implements CustomPacketPayload {
        public static final Type<ActivateKey> TYPE = new Type<>(id("ability_activate_key"));
        public static final StreamCodec<ByteBuf, ActivateKey> STREAM_CODEC =
                ResourceLocation.STREAM_CODEC.map(ActivateKey::new, ActivateKey::abilityId);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * A key went up.
     *
     * @param instanceId the instance whose hotkey it was; empty for a mod's key
     */
    public record Release(ResourceLocation abilityId, Optional<UUID> instanceId) implements CustomPacketPayload {
        public static final Type<Release> TYPE = new Type<>(id("ability_release"));
        public static final StreamCodec<ByteBuf, Release> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Release::abilityId,
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Release::instanceId,
                Release::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** A Vanilla input that may trigger abilities ({@link Trigger} ordinal). */
    public record VanillaTrigger(int trigger) implements CustomPacketPayload {
        public static final Type<VanillaTrigger> TYPE = new Type<>(id("ability_trigger"));
        public static final StreamCodec<ByteBuf, VanillaTrigger> STREAM_CODEC =
                ByteBufCodecs.VAR_INT.map(VanillaTrigger::new, VanillaTrigger::trigger);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Assign or clear the hotkey of an ability or zoom.
     *
     * @param hotkey a {@link Hotkey} name, checked by the server; empty clears it
     */
    public record AssignHotkey(UUID instanceId, ResourceLocation abilityId, Optional<String> hotkey)
            implements CustomPacketPayload {
        public static final Type<AssignHotkey> TYPE = new Type<>(id("ability_hotkey"));
        public static final StreamCodec<ByteBuf, AssignHotkey> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, AssignHotkey::instanceId,
                ResourceLocation.STREAM_CODEC, AssignHotkey::abilityId,
                ByteBufCodecs.optional(ByteBufCodecs.stringUtf8(MAX_HOTKEY_LENGTH)), AssignHotkey::hotkey,
                AssignHotkey::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
