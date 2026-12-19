package io.github.danielosipov.anatomica.spikes;

import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S->C sync payload for {@link SpikeState}.
 */
public record SpikeStatePayload(int entityId, SpikeState state) implements CustomPacketPayload {
    public static final Type<SpikeStatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, "spike_state"));

    public static final StreamCodec<ByteBuf, SpikeStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SpikeStatePayload::entityId,
            SpikeState.STREAM_CODEC, SpikeStatePayload::state,
            SpikeStatePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, SpikeStatePayload::handleClient);
    }

    private static void handleClient(SpikeStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var level = Minecraft.getInstance().level;
            if (level == null) {
                return;
            }
            Entity entity = level.getEntity(payload.entityId());
            if (entity instanceof Player player) {
                player.setData(SpikeState.ATTACHMENT, payload.state());
                player.refreshDimensions();
            }
        });
    }

    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            PacketDistributor.sendToPlayer(sp, new SpikeStatePayload(sp.getId(), SpikeState.get(sp)));
        }
    }

    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            SpikeState state = SpikeState.get(sp);
            Spike1Legless.reconcile(sp, state);
            Spike4Deficits.reconcileMainArm(sp, state);
            sp.refreshDimensions();
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp, new SpikeStatePayload(sp.getId(), state));
        }
    }

    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer watcher && event.getTarget() instanceof Player target) {
            PacketDistributor.sendToPlayer(watcher, new SpikeStatePayload(target.getId(), SpikeState.get(target)));
        }
    }
}
