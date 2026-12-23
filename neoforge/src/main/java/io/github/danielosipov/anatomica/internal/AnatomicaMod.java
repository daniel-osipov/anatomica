package io.github.danielosipov.anatomica.internal;

import com.mojang.logging.LogUtils;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.internal.body.LeglessLocomotionHandler;
import io.github.danielosipov.anatomica.internal.content.ItemBindings;
import io.github.danielosipov.anatomica.internal.decay.DecayEvents;
import io.github.danielosipov.anatomica.internal.mob.MobLoadoutEvents;
import io.github.danielosipov.anatomica.internal.procedure.ProcedureLifecycleEvents;
import io.github.danielosipov.anatomica.internal.client.AnatomicaClient;
import io.github.danielosipov.anatomica.internal.content.AnatomicaContent;
import io.github.danielosipov.anatomica.internal.content.AttachOnUse;
import io.github.danielosipov.anatomica.internal.command.AnatomicaCommands;
import io.github.danielosipov.anatomica.internal.data.AnatomicaDataReloadListener;
import io.github.danielosipov.anatomica.internal.gametest.AnatomicaGameTests;
import io.github.danielosipov.anatomica.internal.network.AnatomicaNetwork;
import io.github.danielosipov.anatomica.internal.inspection.InspectionEvents;
import io.github.danielosipov.anatomica.internal.network.BodySyncEvents;
import io.github.danielosipov.anatomica.internal.runtime.EffectHookDispatcher;
import io.github.danielosipov.anatomica.internal.runtime.EffectReconciler;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeTicker;
import io.github.danielosipov.anatomica.internal.storage.BodyApiImpl;
import io.github.danielosipov.anatomica.internal.config.AnatomicaServerConfig;
import io.github.danielosipov.anatomica.internal.corpse.CorpseContent;
import net.neoforged.fml.config.ModConfig;
import io.github.danielosipov.anatomica.internal.death.DeathEvents;
import io.github.danielosipov.anatomica.internal.deficit.BreathingEnforcement;
import io.github.danielosipov.anatomica.internal.deficit.DeficitEnforcement;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * NeoForge entry point for Anatomica.
 */
@Mod(AnatomicaMod.MOD_ID)
public final class AnatomicaMod {
    public static final String MOD_ID = "anatomica";
    public static final Logger LOGGER = LogUtils.getLogger();

    public AnatomicaMod(IEventBus modBus, ModContainer container) {
        BodyAttachments.register(modBus);
        AnatomicaContent.register(modBus);
        CorpseContent.register(modBus);
        container.registerConfig(ModConfig.Type.SERVER, AnatomicaServerConfig.SPEC);
        modBus.addListener(AnatomicaNetwork::register);
        modBus.addListener(AnatomicaGameTests::register);

        var gameBus = NeoForge.EVENT_BUS;
        gameBus.addListener(AnatomicaDataReloadListener::onAddReloadListeners);
        gameBus.addListener(ItemBindings::onTagsUpdated);
        gameBus.addListener(BodySyncEvents::onDatapackSync);
        gameBus.addListener(BodySyncEvents::onPlayerLoggedIn);
        gameBus.addListener(BodySyncEvents::onPlayerRespawn);
        gameBus.addListener(BodySyncEvents::onPlayerChangedDimension);
        gameBus.addListener(BodySyncEvents::onStartTracking);
        gameBus.addListener(InspectionEvents::onStopTracking);
        gameBus.addListener(InspectionEvents::onLoggedOut);
        gameBus.addListener(InspectionEvents::onRespawn);
        gameBus.addListener(DeathEvents::onClone);
        gameBus.addListener(LeglessLocomotionHandler::onEntitySize);
        gameBus.addListener(LeglessLocomotionHandler::onEntityJoinLevel);
        gameBus.addListener(LeglessLocomotionHandler::onPlayerTick);
        gameBus.addListener(LeglessLocomotionHandler::onPlayerTickPost);
        gameBus.addListener(LeglessLocomotionHandler::onLivingJump);
        gameBus.addListener(AnatomicaCommands::register);
        gameBus.addListener(EventPriority.HIGH, DeathEvents::onLivingDeathPrevent);
        gameBus.addListener(EventPriority.LOWEST, ProcedureLifecycleEvents::onLivingDeath);
        gameBus.addListener(EventPriority.LOWEST, DeathEvents::onLivingDeathRoute);
        gameBus.addListener(ProcedureLifecycleEvents::onLoggedOut);
        gameBus.addListener(ProcedureLifecycleEvents::onServerStopping);
        gameBus.addListener(ProcedureLifecycleEvents::onUseTotem);
        gameBus.addListener(EventPriority.HIGH, DeficitEnforcement::onUseTotem);
        gameBus.addListener(EventPriority.LOWEST, DeathEvents::onTotemUsed);
        gameBus.addListener(DeficitEnforcement::onPlayerTick);
        gameBus.addListener(DeficitEnforcement::onLoggedOut);
        gameBus.addListener(DeficitEnforcement::onClientInformationUpdated);
        gameBus.addListener(DeficitEnforcement::onRightClickItem);
        // After it, so that who has no hands to use an item cannot attach one either.
        gameBus.addListener(AttachOnUse::onRightClickItem);
        gameBus.addListener(DeficitEnforcement::onRightClickBlock);
        gameBus.addListener(DeficitEnforcement::onUseItemStart);
        gameBus.addListener(DeficitEnforcement::onUseItemTick);
        gameBus.addListener(DeficitEnforcement::onUseItemFinish);
        gameBus.addListener(DeficitEnforcement::onAttackEntity);
        gameBus.addListener(DeficitEnforcement::onItemPickup);
        gameBus.addListener(DeficitEnforcement::onEffectApplicable);
        gameBus.addListener(DeficitEnforcement::onEnderManAnger);
        gameBus.addListener(BreathingEnforcement::onBreathe);
        gameBus.addListener(BreathingEnforcement::onDrown);
        gameBus.addListener(DecayEvents::onPlayerTick);
        gameBus.addListener(RuntimeTicker::onPlayerTickPost);
        gameBus.addListener(RuntimeTicker::onEntityTickPost);
        gameBus.addListener(MobLoadoutEvents::onFinalizeSpawn);
        gameBus.addListener(MobLoadoutEvents::onEntityTickPre);
        gameBus.addListener(MobLoadoutEvents::onConverted);
        gameBus.addListener(DeathEvents::onMobDrops);
        gameBus.addListener(RuntimeTicker::onLoggedIn);
        gameBus.addListener(RuntimeTicker::onRespawn);
        gameBus.addListener(RuntimeTicker::onLoggedOut);
        gameBus.addListener(EventPriority.LOWEST, RuntimeTicker::onChangeGameMode);
        gameBus.addListener(RuntimeTicker::onEntityLeaveLevel);
        gameBus.addListener(EffectHookDispatcher::onDamagePost);
        gameBus.addListener(EffectHookDispatcher::onIncomingDamage);
        gameBus.addListener(EffectReconciler::onEffectApplicable);
        gameBus.addListener(EffectHookDispatcher::onJump);
        gameBus.addListener(EffectHookDispatcher::onUseItemFinish);
        gameBus.addListener(DecayEvents::onContainerOpen);

        if (FMLEnvironment.dist == Dist.CLIENT) {
            AnatomicaClient.init(modBus, gameBus, container);
        }

        AnatomicaApi.setProvider(new BodyApiImpl());
        LOGGER.info("Anatomica initialized (API bootstrap active)");
    }
}
