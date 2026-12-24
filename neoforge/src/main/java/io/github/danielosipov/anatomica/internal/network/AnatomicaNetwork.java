package io.github.danielosipov.anatomica.internal.network;

import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.deficit.DeficitEnforcement;
import io.github.danielosipov.anatomica.internal.client.ClientPayloadHandler;
import io.github.danielosipov.anatomica.internal.inspection.InspectionPayloads;
import io.github.danielosipov.anatomica.internal.inspection.InspectionServiceImpl;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.runtime.AbilityServerHandler;
import io.github.danielosipov.anatomica.internal.runtime.ResourceEnvironments;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeClocks;
import io.github.danielosipov.anatomica.internal.storage.OwnerResources;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Registers Anatomica S-&gt;C payloads (datapack schemas, owner full body, and public-only appearance) and the
 * C-&gt;S ability input payloads.
 */
public final class AnatomicaNetwork {
    private static final String PROTOCOL_VERSION = "11";

    private AnatomicaNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToClient(
                SyncDatapackPayload.TYPE,
                SyncDatapackPayload.STREAM_CODEC,
                AnatomicaNetwork::handleDatapack
        );
        registrar.playToClient(
                SyncOwnerBodyPayload.TYPE,
                SyncOwnerBodyPayload.STREAM_CODEC,
                AnatomicaNetwork::handleOwnerBody
        );
        registrar.playToClient(
                SyncAppearancePayload.TYPE,
                SyncAppearancePayload.STREAM_CODEC,
                AnatomicaNetwork::handleAppearance
        );
        registrar.playToClient(InspectionPayloads.SyncInspected.TYPE, InspectionPayloads.SyncInspected.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientPayloadHandler.handleInspected(payload)));
        registrar.playToServer(InspectionPayloads.Release.TYPE, InspectionPayloads.Release.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> InspectionServiceImpl.INSTANCE.onReleased(
                        (ServerPlayer) context.player(), payload.entityId())));
        registrar.playToServer(AbilityPayloads.Activate.TYPE, AbilityPayloads.Activate.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        AbilityServerHandler.onActivate((ServerPlayer) context.player(), payload.instanceId(),
                                payload.abilityId(), payload.held())));
        registrar.playToServer(AbilityPayloads.ActivateKey.TYPE, AbilityPayloads.ActivateKey.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        AbilityServerHandler.onActivateKey((ServerPlayer) context.player(), payload.abilityId())));
        registrar.playToServer(AbilityPayloads.Release.TYPE, AbilityPayloads.Release.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> AbilityServerHandler.onRelease(
                        (ServerPlayer) context.player(), payload.abilityId(), payload.instanceId())));
        registrar.playToServer(AbilityPayloads.VanillaTrigger.TYPE, AbilityPayloads.VanillaTrigger.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        AbilityServerHandler.onTrigger((ServerPlayer) context.player(), payload.trigger())));
        registrar.playToServer(AbilityPayloads.AssignHotkey.TYPE, AbilityPayloads.AssignHotkey.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> AbilityServerHandler.onAssignHotkey(
                        (ServerPlayer) context.player(), payload.instanceId(), payload.abilityId(), payload.hotkey())));
        registrar.playToClient(NotificationPayload.TYPE, NotificationPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        ClientPayloadHandler.handleNotification(payload.notification())));
        registrar.playToServer(DeficitPayloads.AutoMainArm.TYPE, DeficitPayloads.AutoMainArm.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        DeficitEnforcement.setAutoMainArm((ServerPlayer) context.player(), payload.enabled())));
    }

    private static void handleDatapack(SyncDatapackPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPayloadHandler.handleDatapack(payload.data()));
    }

    private static void handleOwnerBody(SyncOwnerBodyPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPayloadHandler.handleOwnerBody(payload.entityId(), payload.state(),
                payload.resources()));
    }

    private static void handleAppearance(SyncAppearancePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPayloadHandler.handleAppearance(payload.entityId(), payload.appearance()));
    }

    public static void sendIfSupported(ServerPlayer player, CustomPacketPayload payload) {
        // The connection of a fake player has no channel to ask.
        if (player.connection != null && !player.isFakePlayer() && player.connection.hasChannel(payload)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public static void sendOwnerBody(ServerPlayer player, BodyState state) {
        sendIfSupported(player, ownerBodyPayload(player, state));
    }

    /** The owner sync: the body plus the resources only the server can compute (Spec 13.1, 15.2). */
    public static SyncOwnerBodyPayload ownerBodyPayload(ServerPlayer player, BodyState state) {
        AnatomicaDataPack pack = AnatomicaRuntime.body().serverDataPack();
        return new SyncOwnerBodyPayload(player.getId(), state, OwnerResources.of(state,
                BodyEvaluator.evaluate(state, pack, player.getUUID()), pack, ResourceEnvironments.of(player),
                RuntimeClocks.worldTime(player.server)));
    }

    public static void sendAppearanceToTrackers(Entity holder, BodyAppearance appearance) {
        SyncAppearancePayload payload = new SyncAppearancePayload(holder.getId(), appearance);
        if (holder.level().getChunkSource() instanceof ServerChunkCache chunkCache) {
            for (ServerPlayer tracker : chunkCache.chunkMap.getPlayers(holder.chunkPosition(), false)) {
                if (tracker != holder) {
                    sendIfSupported(tracker, payload);
                }
            }
        }
    }

    public static void sendAppearanceToWatcher(ServerPlayer watcher, int targetEntityId, BodyAppearance appearance) {
        sendIfSupported(watcher, new SyncAppearancePayload(targetEntityId, appearance));
    }

    /**
     * Syncs loaded {@link AnatomicaDataPack} definitions from server to client.
     */
    public record SyncDatapackPayload(AnatomicaDataPack data) implements CustomPacketPayload {
        public static final Type<SyncDatapackPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "sync_datapack"));
        public static final StreamCodec<ByteBuf, SyncDatapackPayload> STREAM_CODEC = StreamCodec.composite(
                BodyStreamCodecs.DATAPACK_STREAM_CODEC, SyncDatapackPayload::data,
                SyncDatapackPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Syncs complete persisted {@link BodyState} exclusively to the owning player.
     */
    public record SyncOwnerBodyPayload(int entityId, BodyState state, OwnerResources resources)
            implements CustomPacketPayload {
        public static final Type<SyncOwnerBodyPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "sync_owner_body"));
        public static final StreamCodec<ByteBuf, SyncOwnerBodyPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SyncOwnerBodyPayload::entityId,
                BodyStreamCodecs.BODY_STATE_STREAM_CODEC, SyncOwnerBodyPayload::state,
                OwnerResources.STREAM_CODEC, SyncOwnerBodyPayload::resources,
                SyncOwnerBodyPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Syncs public-only {@link BodyAppearance} (visible limbs + legless flag) to tracking players.
     */
    public record SyncAppearancePayload(int entityId, BodyAppearance appearance) implements CustomPacketPayload {
        public static final Type<SyncAppearancePayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "sync_appearance"));
        public static final StreamCodec<ByteBuf, SyncAppearancePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SyncAppearancePayload::entityId,
                BodyStreamCodecs.BODY_APPEARANCE_STREAM_CODEC, SyncAppearancePayload::appearance,
                SyncAppearancePayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
