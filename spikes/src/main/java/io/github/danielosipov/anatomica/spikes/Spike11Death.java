package io.github.danielosipov.anatomica.spikes;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Spike 11: death ordering, Totem on self-termination and vital failure, prevent-death, death routing timing,
 * persisted grace timers, and attachments on a plain (corpse) entity.
 */
public final class Spike11Death {
    public static final ResourceKey<DamageType> SELF_TERMINATION = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, "self_termination"));
    public static final ResourceKey<DamageType> VITAL_FAILURE = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, "vital_failure"));
    public static final int GRACE_FULL_TICKS = 200;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, AnatomicaSpikesMod.MOD_ID);

    /** Remaining grace ticks, -1 = no lethal deficit. Persisted, not copied on death. */
    public static final Supplier<AttachmentType<Integer>> GRACE = ATTACHMENTS.register("grace",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).build());
    /** Routing result written during LivingDeathEvent and read back in Clone. */
    public static final Supplier<AttachmentType<String>> ROUTE = ATTACHMENTS.register("route",
            () -> AttachmentType.builder(() -> "").serialize(Codec.STRING).build());
    /** Body copy stand-in on a corpse entity. */
    public static final Supplier<AttachmentType<String>> CORPSE_BODY = ATTACHMENTS.register("corpse_body",
            () -> AttachmentType.builder(() -> "").serialize(Codec.STRING).build());

    /** Observed event order (test probe). */
    public static final List<String> ORDER = new ArrayList<>();
    /** Holders with a one-shot prevent-death charge. */
    public static final Set<UUID> PREVENT = new HashSet<>();

    private Spike11Death() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    public static DamageSource source(Player player, ResourceKey<DamageType> key) {
        return player.damageSources().source(key);
    }

    /** A Totem in a hand whose arm is missing cannot be used; a vital-failure Totem save restarts the timer. */
    public static void onUseTotem(LivingUseTotemEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        ORDER.add("totem:" + event.getHandHolding());
        SpikeState state = SpikeState.get(player);
        HumanoidArm arm = event.getHandHolding() == InteractionHand.MAIN_HAND
                ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean missing = arm == HumanoidArm.LEFT ? state.missingLeftArm() : state.missingRightArm();
        if (missing) {
            ORDER.add("totem_refused");
            event.setCanceled(true);
            return;
        }
        if (event.getSource().is(VITAL_FAILURE) && player.getData(GRACE) >= 0) {
            player.setData(GRACE, GRACE_FULL_TICKS);
        }
    }

    /** Normal priority: prevent-death cancels and must restore health itself (health is still 0). */
    public static void onLivingDeath(LivingDeathEvent event) {
        ORDER.add("death");
        if (PREVENT.remove(event.getEntity().getUUID())) {
            event.setCanceled(true);
            event.getEntity().setHealth(1.0F);
            ORDER.add("prevented");
        }
    }

    /** LOWEST, uncancelled only: routing on the dying entity. */
    public static void onLivingDeathRoute(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean keep = player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY);
        boolean isVoid = event.getSource().is(DamageTypes.FELL_OUT_OF_WORLD);
        player.setData(ROUTE, "keep=" + keep + ",void=" + isVoid);
        player.setData(GRACE, -1);
        ORDER.add("route");
    }

    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath()) {
            event.getEntity().setData(ROUTE, event.getOriginal().getData(ROUTE));
            ORDER.add("clone");
        }
    }

    /** Server-side countdown while alive and not in Creative/Spectator; kills with vital failure at 0. */
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.isAlive()) {
            tickGrace(player);
        }
    }

    public static void tickGrace(ServerPlayer player) {
        int remaining = player.getData(GRACE);
        if (remaining < 0 || player.isCreative() || player.isSpectator()) {
            return;
        }
        if (remaining > 0) {
            player.setData(GRACE, remaining - 1);
            return;
        }
        player.hurt(source(player, VITAL_FAILURE), Float.MAX_VALUE);
    }
}
