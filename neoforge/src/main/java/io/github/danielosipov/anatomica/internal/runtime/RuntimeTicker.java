package io.github.danielosipov.anatomica.internal.runtime;

import io.github.danielosipov.anatomica.api.runtime.MaturationStageReachedEvent;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.resource.ResourceEnvironment;
import io.github.danielosipov.anatomica.core.runtime.RuntimeTick;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.data.UnknownVariants;
import io.github.danielosipov.anatomica.internal.deficit.GraceTimerTicker;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Drives runtime state for online holders: pools, timed inactive reasons and upkeep when {@link PowerWatch} says so,
 * everything else every {@code poll_interval_ticks} (and on login), {@code on_tick} hooks, and the owned mob-effect
 * refresh.
 */
public final class RuntimeTicker {
    private RuntimeTicker() {}

    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        AbilityServerHandler.releaseLost(player);
        if (!player.isAlive()) {
            return;
        }
        long now = RuntimeClocks.worldTime(player.server);
        passIfDue(player, now, 0);
        GraceTimerTicker.tick(player);
        EffectHookDispatcher.onTick(player, now);
        AbilityServerHandler.onTick(player, now);
    }

    /** Mobs with a body: the same, without grace timers and abilities (Spec 4.1). */
    public static void onEntityTickPost(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof Mob mob && BodyHolders.isActive(mob) && mob.isAlive()) {
            long now = RuntimeClocks.worldTime(mob.getServer());
            passIfDue(mob, now, mob.getId());
            EffectHookDispatcher.onTick(mob, now);
        }
    }

    /** @param offset shifts the poll, so that many mobs do not share one tick (Spike 17) */
    private static void passIfDue(LivingEntity holder, long now, int offset) {
        AnatomicaDataPack pack = RuntimeServiceImpl.pack();
        ResourceEnvironment environment = ResourceEnvironments.ticked(holder);
        if ((now + offset) % pack.model(ModelSections.RUNTIME).pollIntervalTicks() == 0
                || PowerWatch.due(holder, RuntimeServiceImpl.state(holder), pack, environment, now)) {
            pass(holder, environment);
        }
    }

    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            RuntimeServiceImpl.state(player).implants().values().forEach(inst ->
                    UnknownVariants.check(RuntimeServiceImpl.pack(), inst.implantId(), inst.variant()));
            poll(player);
        }
    }

    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            poll(player);
            if (!event.isEndConquered()) {
                for (ImplantInstanceRecord inst : RuntimeServiceImpl.state(player).implants().values()) {
                    if (!inst.inactive()) {
                        EffectHookDispatcher.lifecycle(player, inst, EffectBlock.HookKind.RESPAWN, Optional.empty());
                    }
                }
            }
        }
    }

    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            RuntimeServiceImpl.checkpointQuietly(player);
            AbilityServerHandler.forget(player);
            PowerWatch.forget(player);
        }
        EffectReconciler.forget(event.getEntity());
        AnatomicaRuntime.body().forget(event.getEntity());
    }

    /**
     * Drops per-player runtime caches of destroyed player entities (fake and mock players never log out), and the body
     * change baseline of other destroyed holders such as corpses. A player's baseline outlives its death (respawn).
     * Mobs are forgotten on every way out: an unloaded one may never come back.
     */
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof Mob mob) {
            if (BodyHolders.isActive(mob)) {
                forget(mob);
            }
            return;
        }
        Entity.RemovalReason reason = event.getEntity().getRemovalReason();
        if (reason == null || !reason.shouldDestroy()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            EffectReconciler.forget(player);
            PowerWatch.forget(player);
            AbilityServerHandler.forget(player);
        } else if (!(event.getEntity() instanceof Player)) {
            AnatomicaRuntime.body().forget(event.getEntity());
        }
    }

    /** Drops every runtime cache of a mob that left or lost its body. */
    public static void forget(Mob mob) {
        EffectReconciler.forget(mob);
        PowerWatch.forget(mob);
        AnatomicaRuntime.body().forget(mob);
    }

    /** Pools are checkpointed at the rates of the old game mode (Spec 6.3). */
    public static void onChangeGameMode(PlayerEvent.PlayerChangeGameModeEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            RuntimeServiceImpl.checkpointNow(player);
        }
    }

    /** A full pass now: pools, upkeep, maturation, expired inactive reasons, requirements and the mob-effect refresh. */
    public static void poll(LivingEntity holder) {
        pass(holder, ResourceEnvironments.of(holder));
    }

    private static void pass(LivingEntity holder, ResourceEnvironment environment) {
        AnatomicaDataPack pack = RuntimeServiceImpl.pack();
        BodyState before = RuntimeServiceImpl.state(holder);
        EffectReconciler.recheckRequirements(holder);
        RuntimeTick.Result result = RuntimeTick.run(pack, holder.getUUID(), before, RuntimeClocks.of(holder), environment);
        // Net rates and allocation maxima depend on the environment, so it can change what the owner sees by itself.
        boolean resync = PowerWatch.settled(holder, result.state(), pack, environment, result.power().nextEvent());
        if (result.state() != before) {
            AnatomicaRuntime.body().commitRuntime(holder, result.state());
        } else if (resync) {
            AnatomicaRuntime.body().refreshAndSyncOwner(holder);
        } else {
            EffectReconciler.reconcile(holder);
        }
        // A requirement of a conceal block can flip without any change to the body (Spec 11.6).
        AnatomicaRuntime.body().syncAppearanceIfChanged(holder);
        RuntimeServiceImpl.announce(holder, before, result.power(), List.of());
        for (RuntimeTick.StageReached stage : result.stages()) {
            ImplantInstanceRecord inst = before.implants().get(stage.instanceId());
            NeoForge.EVENT_BUS.post(new MaturationStageReachedEvent(holder, stage.instanceId(),
                    IdConvert.toMc(inst.implantId()), stage.counter(), stage.stage()));
        }
    }
}
