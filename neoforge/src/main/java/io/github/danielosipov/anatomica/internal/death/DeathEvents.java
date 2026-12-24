package io.github.danielosipov.anatomica.internal.death;

import io.github.danielosipov.anatomica.api.death.ImplantDeathEvent;
import io.github.danielosipov.anatomica.api.effect.EffectContext;
import io.github.danielosipov.anatomica.api.effect.EffectTrigger;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.death.DeathOutcome;
import io.github.danielosipov.anatomica.core.death.DeathPrevention;
import io.github.danielosipov.anatomica.core.death.DeathRouter;
import io.github.danielosipov.anatomica.core.death.DeathRouting;
import io.github.danielosipov.anatomica.core.deficit.GraceTimers;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import io.github.danielosipov.anatomica.internal.content.BodyItems;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.deficit.DeficitAccess;
import io.github.danielosipov.anatomica.internal.runtime.ActionExecutor;
import io.github.danielosipov.anatomica.internal.runtime.EffectHookDispatcher;
import io.github.danielosipov.anatomica.internal.runtime.RequirementBridge;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeClocks;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Death of a body holder (Spec 16.1, Spike 11). A mob only drops its implants ({@link #onMobDrops}).
 *
 * <ol>
 *   <li>{@code prevent_death} cancels a death at HIGH priority; Vanilla Totems were already checked before
 *       {@link LivingDeathEvent} fires.</li>
 *   <li>At LOWEST, after procedure auto-abort, a real death runs {@code on_death} hooks, posts
 *       {@link ImplantDeathEvent} per implant, routes the body, spawns the corpse or drops items, and writes the
 *       respawn body onto the dying player.</li>
 *   <li>{@link PlayerEvent.Clone} only copies that body, so routing never runs twice.</li>
 * </ol>
 */
public final class DeathEvents {
    public static final ResourceKey<DamageType> VITAL_FAILURE = key("vital_failure");
    public static final ResourceKey<DamageType> SELF_TERMINATION = key("self_termination");

    private DeathEvents() {}

    private static ResourceKey<DamageType> key(String path) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, path));
    }

    public static DamageSource source(ServerPlayer player, ResourceKey<DamageType> type) {
        return new DamageSource(player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(type));
    }

    /**
     * Deals lethal damage of {@code type}; a Totem may still save. Fails during spawn protection (Spike 11), so
     * callers that must kill retry.
     *
     * @return whether the damage was applied
     */
    public static boolean kill(ServerPlayer player, ResourceKey<DamageType> type) {
        return player.hurt(source(player, type), Float.MAX_VALUE);
    }

    /** A successful Totem restarts every running grace timer (Spec 9.7). Registered at LOWEST, uncancelled only. */
    public static void onTotemUsed(LivingUseTotemEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            restartGraceTimers(player);
        }
    }

    /** {@code prevent_death} of an effective implant (Spec 8.2). Bypassing damage ({@code /kill}, Void) is final. */
    public static void onLivingDeathPrevent(LivingDeathEvent event) {
        LivingEntity holder = event.getEntity();
        if (!BodyHolders.isActive(holder)
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        AnatomicaDataPack pack = AnatomicaRuntime.body().serverDataPack();
        BodyState state = BodyHolders.state(holder);
        long now = RuntimeClocks.worldTime(holder.getServer());
        Optional<DeathPrevention.Save> save = DeathPrevention.choose(pack, state, holder.getUUID(), now,
                RequirementBridge.env(holder, Optional.of(event.getSource())));
        if (save.isEmpty()) {
            return;
        }
        event.setCanceled(true);
        holder.setHealth(save.get().block().health());
        AnatomicaRuntime.body().commitRuntime(holder, save.get().updated());
        if (holder instanceof ServerPlayer player) {
            restartGraceTimers(player);
        }
        ImplantInstanceRecord saver = state.implants().get(save.get().instanceId());
        AnatomicaId implantId = saver.implantId();
        ActionExecutor.run(holder, new EffectContext(holder, Optional.of(save.get().instanceId()),
                Optional.of(IdConvert.toMc(implantId)), EffectTrigger.PREVENT_DEATH,
                Optional.ofNullable(event.getSource().getEntity()), OptionalDouble.empty(),
                Optional.of(event.getSource()), Optional.empty(), EffectHookDispatcher.level(holder, saver)),
                save.get().block().actions());
    }

    /** Routes a body that really dies. Registered at LOWEST without cancelled events, after procedure abort. */
    public static void onLivingDeathRoute(LivingDeathEvent event) {
        LivingEntity holder = event.getEntity();
        if (!BodyHolders.isActive(holder)) {
            return;
        }
        holder.removeData(BodyAttachments.DEATH_ROUTED); // left over if another mod revived this player before
        EffectHookDispatcher.onDeath(holder, Optional.ofNullable(event.getSource().getEntity()), event.getSource());
        if (!(holder instanceof ServerPlayer player)) {
            return; // a mob's implants join its loot: onMobDrops
        }

        AnatomicaDataPack pack = AnatomicaRuntime.body().serverDataPack();
        BodyState state = player.getData(BodyAttachments.BODY);
        boolean keepInventory = player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY);
        boolean voidDeath = event.getSource().is(DamageTypes.FELL_OUT_OF_WORLD);

        List<ItemStack> partialDrops = new ArrayList<>();
        Map<UUID, DeathRouting> routing = postDeathEvents(player, state, keepInventory,
                DeathRouter.defaults(state, pack, keepInventory, player.getRandom()::nextDouble), partialDrops);
        // Listeners may have changed the body (for example reset maturation through RuntimeService).
        BodyState current = player.getData(BodyAttachments.BODY);
        DeathOutcome outcome = DeathRouter.route(current, pack, routing, keepInventory, pack.corpse().enabled(),
                voidDeath, player.getUUID(), RuntimeClocks.of(player));

        ServerLevel level = player.serverLevel();
        for (ItemPayload payload : outcome.drops()) {
            ItemStack stack = BodyItems.of(player).toStack(payload);
            if (!stack.isEmpty()) {
                player.spawnAtLocation(stack);
            }
        }
        if (outcome.corpseBody().isPresent() && (outcome.corpseHasContents() || !partialDrops.isEmpty())) {
            level.addFreshEntity(CorpseEntity.create(level, player, outcome.corpseBody().get(), partialDrops));
        } else if (!voidDeath) {
            partialDrops.forEach(player::spawnAtLocation);
        }
        player.setData(BodyAttachments.BODY, outcome.respawnBody());
        player.setData(BodyAttachments.DEATH_ROUTED, true);
    }

    /**
     * Whether {@code entity} is a dead player whose body belongs to the respawned one already. While death events still
     * run, the body is the dying player's own and can change.
     */
    public static boolean awaitsRespawn(Entity entity) {
        return entity instanceof ServerPlayer player && player.isDeadOrDying()
                && (player.deathTime > 0 || player.hasData(BodyAttachments.DEATH_ROUTED));
    }

    /**
     * Adds the implants of a dead mob to its loot (Spec 16.1), where other mods see them, if mobs drop loot at all.
     */
    public static void onMobDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !BodyHolders.isActive(mob)
                || !mob.level().getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) {
            return;
        }
        AnatomicaDataPack pack = AnatomicaRuntime.body().serverDataPack();
        BodyState state = BodyHolders.state(mob);
        List<ItemStack> stacks = new ArrayList<>();
        Map<UUID, DeathRouting> routing = postDeathEvents(mob, state, false,
                DeathRouter.mobDefaults(state, pack, mob.getRandom()::nextDouble), stacks);
        for (ItemPayload payload : DeathRouter.mobDrops(BodyHolders.state(mob), pack, routing, RuntimeClocks.of(mob))) {
            stacks.add(BodyItems.of(mob).toStack(payload));
        }
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) {
                ItemEntity item = new ItemEntity(mob.level(), mob.getX(), mob.getY(), mob.getZ(), stack);
                item.setDefaultPickUpDelay();
                event.getDrops().add(item);
            }
        }
    }

    /** Posts {@link ImplantDeathEvent} per routed implant and returns the routing that listeners left. */
    private static Map<UUID, DeathRouting> postDeathEvents(LivingEntity holder, BodyState state, boolean keepInventory,
            Map<UUID, DeathRouting> defaults, List<ItemStack> partialDrops) {
        Map<UUID, DeathRouting> routing = new LinkedHashMap<>();
        defaults.forEach((instanceId, defaultRouting) -> {
            ImplantInstanceRecord inst = state.implants().get(instanceId);
            ImplantDeathEvent posted = NeoForge.EVENT_BUS.post(new ImplantDeathEvent(holder, instanceId,
                    IdConvert.toMc(inst.implantId()), keepInventory, toApi(defaultRouting)));
            routing.put(instanceId, toCore(posted.routing()));
            partialDrops.addAll(posted.partialDrops());
        });
        return routing;
    }

    /** The routed body moves to the respawned player unchanged; dimension returns copy it as well. */
    public static void onClone(PlayerEvent.Clone event) {
        Player original = event.getOriginal();
        event.getEntity().setData(BodyAttachments.BODY, original.getData(BodyAttachments.BODY));
    }

    static void restartGraceTimers(ServerPlayer player) {
        BodyState state = player.getData(BodyAttachments.BODY);
        if (state.graceTimers().isEmpty()) {
            return;
        }
        long grace = AnatomicaRuntime.body().serverDataPack().model(ModelSections.PROCEDURE).vitalGraceTicks();
        Map<AnatomicaId, Integer> reset = GraceTimers.resetAll(
                state.graceTimers(), DeficitAccess.profile(player).lethal(), grace);
        AnatomicaRuntime.body().commitRuntime(player, state.withGraceTimers(reset));
    }

    static io.github.danielosipov.anatomica.api.death.DeathRouting toApi(DeathRouting routing) {
        return io.github.danielosipov.anatomica.api.death.DeathRouting.valueOf(routing.name());
    }

    static DeathRouting toCore(io.github.danielosipov.anatomica.api.death.DeathRouting routing) {
        return DeathRouting.valueOf(routing.name());
    }
}
