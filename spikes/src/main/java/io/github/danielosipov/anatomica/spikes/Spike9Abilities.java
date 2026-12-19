package io.github.danielosipov.anatomica.spikes;

import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Spike 9 (server): 4 ability slots with server-stored bindings, C2S activation, Vanilla input triggers
 * (mid-air jump, attack, server-detected double sneak), validation and rate limiting.
 */
public final class Spike9Abilities {
    public static final int SLOT_COUNT = 4;
    static final Set<String> KNOWN_ABILITIES = Set.of("glow", "leap");
    static final int COOLDOWN_TICKS = 40;
    static final int MIN_INTERVAL_TICKS = 4;
    static final int DOUBLE_SNEAK_WINDOW_TICKS = 8;

    public enum Result { OK, BAD_SLOT, UNBOUND, UNKNOWN, ON_COOLDOWN, RATE_LIMITED, NOT_ALLOWED }

    public enum Trigger { MID_AIR_JUMP, ATTACK, DOUBLE_SNEAK }

    static final class PlayerData {
        final String[] bindings = new String[SLOT_COUNT];
        final Map<String, Long> readyAt = new HashMap<>();
        long lastPacketTick = Long.MIN_VALUE;
        boolean wasShift;
        long lastShiftPress = Long.MIN_VALUE;
        int triggerCount;
        Trigger lastTrigger;
    }

    private static final Map<UUID, PlayerData> DATA = new HashMap<>();
    /** Client-side mirror of the server-stored bindings (written only on the client thread). */
    static volatile String[] clientBindings = new String[] {"", "", "", ""};

    private Spike9Abilities() {}

    static PlayerData data(ServerPlayer player) {
        return DATA.computeIfAbsent(player.getUUID(), id -> new PlayerData());
    }

    public static Result bind(ServerPlayer player, int slot, String abilityId) {
        if (slot < 0 || slot >= SLOT_COUNT) {
            return Result.BAD_SLOT;
        }
        if (!abilityId.isEmpty() && !KNOWN_ABILITIES.contains(abilityId)) {
            return Result.UNKNOWN;
        }
        data(player).bindings[slot] = abilityId.isEmpty() ? null : abilityId;
        var payload = new BindingsPayload(String.join(",", bindingsOrEmpty(player)));
        if (player.connection != null && player.connection.hasChannel(payload)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
        return Result.OK;
    }

    static String[] bindingsOrEmpty(ServerPlayer player) {
        String[] out = new String[SLOT_COUNT];
        for (int i = 0; i < SLOT_COUNT; i++) {
            String b = data(player).bindings[i];
            out[i] = b == null ? "" : b;
        }
        return out;
    }

    public static Result activate(ServerPlayer player, int slot) {
        if (player.isSpectator() || !player.isAlive()) {
            return Result.NOT_ALLOWED;
        }
        if (slot < 0 || slot >= SLOT_COUNT) {
            return Result.BAD_SLOT;
        }
        PlayerData data = data(player);
        long now = Spike7Clocks.worldTime(player.server);
        if (data.lastPacketTick != Long.MIN_VALUE && now - data.lastPacketTick < MIN_INTERVAL_TICKS) {
            return Result.RATE_LIMITED;
        }
        data.lastPacketTick = now;
        String ability = data.bindings[slot];
        if (ability == null) {
            return Result.UNBOUND;
        }
        if (now < data.readyAt.getOrDefault(ability, Long.MIN_VALUE)) {
            return Result.ON_COOLDOWN;
        }
        data.readyAt.put(ability, now + COOLDOWN_TICKS);
        if ("glow".equals(ability)) {
            player.addEffect(new MobEffectInstance(MobEffects.GLOWING, COOLDOWN_TICKS));
        } else {
            player.setDeltaMovement(player.getDeltaMovement().add(player.getLookAngle().scale(0.8)));
            player.hurtMarked = true;
        }
        return Result.OK;
    }

    /** Server re-check of a client-reported Vanilla input. */
    public static boolean trigger(ServerPlayer player, Trigger trigger) {
        if (player.isSpectator() || !player.isAlive()) {
            return false;
        }
        if (trigger == Trigger.MID_AIR_JUMP
                && (player.onGround() || player.getAbilities().flying || player.isInWater() || player.isPassenger())) {
            return false;
        }
        if (trigger == Trigger.DOUBLE_SNEAK) {
            return false; // never accepted from the client; detected server-side only
        }
        PlayerData data = data(player);
        data.triggerCount++;
        data.lastTrigger = trigger;
        return true;
    }

    /** Server-side double-sneak detection from shift rising edges (cannot be spoofed by packet). */
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            detectDoubleSneak(player, Spike7Clocks.worldTime(player.server));
        }
    }

    static boolean detectDoubleSneak(ServerPlayer player, long now) {
        PlayerData data = data(player);
        boolean shift = player.isShiftKeyDown();
        boolean rising = shift && !data.wasShift;
        data.wasShift = shift;
        if (!rising) {
            return false;
        }
        boolean isDouble = data.lastShiftPress != Long.MIN_VALUE && now - data.lastShiftPress <= DOUBLE_SNEAK_WINDOW_TICKS;
        data.lastShiftPress = isDouble ? Long.MIN_VALUE : now;
        if (isDouble) {
            data.triggerCount++;
            data.lastTrigger = Trigger.DOUBLE_SNEAK;
        }
        return isDouble;
    }

    static void reset(ServerPlayer player) {
        DATA.remove(player.getUUID());
    }

    // ---- payloads ----

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(ActivatePayload.TYPE, ActivatePayload.STREAM_CODEC, (p, ctx) ->
                ctx.enqueueWork(() -> log(ctx, "activate " + p.slot(), activate((ServerPlayer) ctx.player(), p.slot()))));
        registrar.playToServer(TriggerPayload.TYPE, TriggerPayload.STREAM_CODEC, (p, ctx) ->
                ctx.enqueueWork(() -> {
                    Trigger[] values = Trigger.values();
                    boolean ok = p.ordinal() >= 0 && p.ordinal() < values.length
                            && trigger((ServerPlayer) ctx.player(), values[p.ordinal()]);
                    AnatomicaSpikesMod.LOGGER.debug("Spike9 trigger {} -> {}", p.ordinal(), ok);
                }));
        registrar.playToServer(BindPayload.TYPE, BindPayload.STREAM_CODEC, (p, ctx) ->
                ctx.enqueueWork(() -> log(ctx, "bind " + p.slot(), bind((ServerPlayer) ctx.player(), p.slot(), p.abilityId()))));
        registrar.playToClient(BindingsPayload.TYPE, BindingsPayload.STREAM_CODEC, (p, ctx) ->
                ctx.enqueueWork(() -> clientBindings = p.csv().split(",", -1)));
    }

    private static void log(IPayloadContext ctx, String what, Result result) {
        AnatomicaSpikesMod.LOGGER.debug("Spike9 {} from {} -> {}", what, ctx.player().getName().getString(), result);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, path);
    }

    public record ActivatePayload(int slot) implements CustomPacketPayload {
        public static final Type<ActivatePayload> TYPE = new Type<>(id("spike9_activate"));
        public static final StreamCodec<ByteBuf, ActivatePayload> STREAM_CODEC =
                ByteBufCodecs.VAR_INT.map(ActivatePayload::new, ActivatePayload::slot);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record TriggerPayload(int ordinal) implements CustomPacketPayload {
        public static final Type<TriggerPayload> TYPE = new Type<>(id("spike9_trigger"));
        public static final StreamCodec<ByteBuf, TriggerPayload> STREAM_CODEC =
                ByteBufCodecs.VAR_INT.map(TriggerPayload::new, TriggerPayload::ordinal);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record BindPayload(int slot, String abilityId) implements CustomPacketPayload {
        public static final Type<BindPayload> TYPE = new Type<>(id("spike9_bind"));
        public static final StreamCodec<ByteBuf, BindPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, BindPayload::slot,
                ByteBufCodecs.stringUtf8(64), BindPayload::abilityId,
                BindPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record BindingsPayload(String csv) implements CustomPacketPayload {
        public static final Type<BindingsPayload> TYPE = new Type<>(id("spike9_bindings"));
        public static final StreamCodec<ByteBuf, BindingsPayload> STREAM_CODEC =
                ByteBufCodecs.stringUtf8(512).map(BindingsPayload::new, BindingsPayload::csv);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
