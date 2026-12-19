package io.github.danielosipov.anatomica.spikes;

import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Disposable spike mod verifying NeoForge 1.21.1 technical risks (Spikes 1–5).
 */
@Mod(AnatomicaSpikesMod.MOD_ID)
public final class AnatomicaSpikesMod {
    public static final String MOD_ID = "anatomica_spikes";
    public static final Logger LOGGER = LogUtils.getLogger();

    public AnatomicaSpikesMod(IEventBus modBus) {
        SpikeState.register(modBus);
        Spike5Corpse.register(modBus);
        Spike8Registries.register(modBus);
        Spike12Decay.register(modBus);
        Spike11Death.register(modBus);

        modBus.addListener(SpikeStatePayload::register);
        modBus.addListener(Spike9Abilities::register);
        modBus.addListener(SpikeGameTests::register);

        var gameBus = NeoForge.EVENT_BUS;
        gameBus.addListener(SpikeCommands::register);
        gameBus.addListener(SpikeStatePayload::onPlayerLoggedIn);
        gameBus.addListener(SpikeStatePayload::onPlayerRespawn);
        gameBus.addListener(SpikeStatePayload::onStartTracking);

        // Spike 1
        gameBus.addListener(Spike1Legless::onEntitySize);
        gameBus.addListener(Spike1Legless::onPlayerTick);
        gameBus.addListener(Spike1Legless::onLivingJump);

        // Spike 4 (common/server)
        gameBus.addListener(Spike4Deficits::onClientInfoUpdated);
        gameBus.addListener(Spike4Deficits::onPlayerTick);
        gameBus.addListener(Spike4Deficits::onItemPickupPre);
        gameBus.addListener(Spike4Deficits::onAttackEntity);
        gameBus.addListener(Spike4Deficits::onRightClickItem);
        gameBus.addListener(Spike4Deficits::onRightClickBlock);
        gameBus.addListener(Spike4Deficits::onBreakSpeed);
        gameBus.addListener(Spike4Deficits::onUseItemStart);
        gameBus.addListener(Spike4Deficits::onUseItemTick);
        gameBus.addListener(Spike4Deficits::onUseItemFinish);

        // Spike 5 (common/server)
        gameBus.addListener(Spike5Corpse::onPlayerDeath);

        // Spike 8
        gameBus.addListener(Spike8Registries::onAddReloadListeners);
        gameBus.addListener(Spike8Registries::onDatapackSync);

        // Spike 6
        gameBus.addListener(Spike6Procedures::onUseTotem);
        gameBus.addListener(Spike6Procedures::onLivingDeath);
        gameBus.addListener(Spike6Procedures::onLoggedOut);
        gameBus.addListener(Spike6Procedures::onServerStopping);

        // Spike 12
        gameBus.addListener(Spike12Decay::onContainerOpen);
        gameBus.addListener(Spike12Decay::onPlayerTick);
        gameBus.addListener(Spike12Decay::onTooltip);

        // Spike 9
        gameBus.addListener(Spike9Abilities::onPlayerTick);

        // Spike 11
        gameBus.addListener(Spike11Death::onUseTotem);
        gameBus.addListener(Spike11Death::onLivingDeath);
        gameBus.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Spike11Death::onLivingDeathRoute);
        gameBus.addListener(Spike11Death::onClone);
        gameBus.addListener(Spike11Death::onPlayerTick);

        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientHooks.init(modBus, gameBus);
        }

        LOGGER.info("Anatomica Spikes mod initialized (Spikes 1–9, 12 active)");
    }

    private static final class ClientHooks {
        private static void init(IEventBus modBus, IEventBus gameBus) {
            modBus.addListener(Spike2MissingPartsClient::onAddLayers);
            modBus.addListener(Spike3ForeignPartClient::onAddLayers);
            modBus.addListener(Spike4DeficitsClient::onRegisterGuiLayers);
            modBus.addListener(Spike5Corpse::registerRenderers);
            modBus.addListener(Spike12DecayClient::onRegisterDecorations);
            modBus.addListener(Spike9AbilitiesClient::onRegisterKeyMappings);
            modBus.addListener(Spike10PickingClient::onRegisterKeyMappings);
            modBus.addListener(Spike10PickingClient::onAddLayers);
            gameBus.addListener(Spike10PickingClient::onClientTick);
            gameBus.addListener(Spike9AbilitiesClient::onClientTick);
            gameBus.addListener(Spike9AbilitiesClient::onInteractionKey);

            gameBus.addListener(Spike2MissingPartsClient::onRenderPlayerPre);
            gameBus.addListener(Spike2MissingPartsClient::onRenderPlayerPost);
            gameBus.addListener(Spike2MissingPartsClient::onRenderArm);
            gameBus.addListener(Spike3ForeignPartClient::onRenderArm);
            gameBus.addListener(Spike4DeficitsClient::onRenderGuiLayerPre);
            gameBus.addListener(Spike4DeficitsClient::onClientTick);
            gameBus.addListener(Spike4DeficitsClient::onPlaySound);
        }
    }
}
