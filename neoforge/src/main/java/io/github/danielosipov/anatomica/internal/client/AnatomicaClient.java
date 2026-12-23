package io.github.danielosipov.anatomica.internal.client;

import io.github.danielosipov.anatomica.api.client.AbilityKeys;
import io.github.danielosipov.anatomica.api.client.BodyWidget;
import io.github.danielosipov.anatomica.api.client.ClientNotifications;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.client.ability.AbilityInputHandler;
import io.github.danielosipov.anatomica.internal.client.ability.HeldKeys;
import io.github.danielosipov.anatomica.internal.client.ability.RadialMenu;
import io.github.danielosipov.anatomica.internal.client.ability.ZoomController;
import io.github.danielosipov.anatomica.internal.client.gui.BodyWidgetImpl;
import io.github.danielosipov.anatomica.internal.client.gui.PickCaptureLayer;
import io.github.danielosipov.anatomica.internal.client.hud.AnatomicaHudLayer;
import io.github.danielosipov.anatomica.internal.client.hud.HudNotifications;
import io.github.danielosipov.anatomica.internal.client.render.AnatomicaBodyLayer;
import io.github.danielosipov.anatomica.internal.client.render.BodyLayerRegistry;
import io.github.danielosipov.anatomica.internal.client.render.BodyPartItemRenderer;
import io.github.danielosipov.anatomica.internal.client.render.CuboidModelCache;
import io.github.danielosipov.anatomica.internal.client.render.MobBodyLayers;
import io.github.danielosipov.anatomica.internal.corpse.CorpseContent;
import io.github.danielosipov.anatomica.internal.inspection.InspectedBodies;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * Client-side event wiring, isolated behind {@code FMLEnvironment.dist == Dist.CLIENT}.
 */
public final class AnatomicaClient {
    private AnatomicaClient() {}

    public static void init(IEventBus modBus, IEventBus gameBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, AnatomicaClientConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        BodyWidget.setFactory(BodyWidgetImpl::new);
        ClientNotifications.setSink(HudNotifications::show);
        AbilityKeys.setTracker(HeldKeys::isHeld);
        modBus.addListener(EntityRenderersEvent.AddLayers.class, AnatomicaArmorLayer::onAddLayers);
        modBus.addListener(EntityRenderersEvent.AddLayers.class, AnatomicaBodyLayer::onAddLayers);
        modBus.addListener(MobBodyLayers::onAddLayers);
        modBus.addListener(PickCaptureLayer::onAddLayers);
        modBus.addListener(BodyLayerRegistry::onClientSetup);
        modBus.addListener(BodyPartItemRenderer::onClientSetup);
        modBus.addListener(BodyPartItemRenderer::onRegisterClientExtensions);
        modBus.addListener(AnatomicaClient::onRegisterRenderers);
        modBus.addListener(DeficitClient::onRegisterGuiLayers);
        modBus.addListener(AnatomicaHudLayer::onRegisterGuiLayers);
        modBus.addListener(AnatomicaHudLayer::onClientSetup);
        modBus.addListener(HeldKeys::onClientSetup);
        modBus.addListener(ZoomController::onRegisterGuiLayers);
        modBus.addListener(RadialMenu::onRegisterGuiLayers);
        modBus.addListener(DeficitClient::onConfigReloading);
        modBus.addListener(AnatomicaKeyMappings::onRegister);
        modBus.addListener(FreshnessClient::onRegisterDecorations);

        // Register Pre at LOWEST (with receiveCanceled=false) so canceled renders never push PoseStack/RENDER_STACK.
        gameBus.addListener(EventPriority.LOWEST, MissingPartsClientRenderer::onRenderPlayerPre);
        gameBus.addListener(EventPriority.HIGHEST, MissingPartsClientRenderer::onRenderPlayerPost);
        gameBus.addListener(EventPriority.LOWEST, MissingPartsClientRenderer::onRenderLivingPre);
        gameBus.addListener(EventPriority.HIGHEST, MissingPartsClientRenderer::onRenderLivingPost);
        gameBus.addListener(MissingPartsClientRenderer::onRenderNameTag);
        gameBus.addListener(MissingPartsClientRenderer::onRenderArm);
        gameBus.addListener(EventPriority.HIGHEST, LeglessClientInputHandler::onMovementInputUpdate);
        gameBus.addListener(AnatomicaClient::onLoggingOut);
        gameBus.addListener(DeficitClient::onLoggingIn);
        gameBus.addListener(DeficitClient::onClientTick);
        gameBus.addListener(DeficitClient::onPlaySound);
        gameBus.addListener(DeficitClient::onRenderGuiLayerPre);
        gameBus.addListener(FreshnessClient::onTooltip);
        gameBus.addListener(AbilityClientInput::onClientTick);
        gameBus.addListener(AbilityClientInput::onInteractionKey);
        gameBus.addListener(AbilityInputHandler::onKey);
        gameBus.addListener(AbilityInputHandler::onMouseButton);
        gameBus.addListener(AbilityInputHandler::onScroll);
        // Last, so that the menu only closes for a screen that really opens.
        gameBus.addListener(EventPriority.LOWEST, AbilityInputHandler::onScreenOpening);
        gameBus.addListener(AbilityInputHandler::onClientTickPre);
        gameBus.addListener(RadialMenu::onRenderGuiLayerPre);
        gameBus.addListener(HudNotifications::onClientTick);
        gameBus.addListener(ZoomController::onComputeFov);
        gameBus.addListener(ZoomController::onComputeFovModifier);
        gameBus.addListener(ZoomController::onPlayerTurn);
        gameBus.addListener(ZoomController::onRenderHand);
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        AnatomicaRuntime.body().resetClientDataPack();
        CuboidModelCache.clear();
        SkinCache.clear();
        InspectedBodies.clear();
        HudNotifications.reset();
        ZoomController.reset();
        HeldKeys.reset();
    }

    private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(io.github.danielosipov.anatomica.internal.corpse.CorpseContent.CORPSE.get(),
                CorpseRenderer::new);
    }
}
