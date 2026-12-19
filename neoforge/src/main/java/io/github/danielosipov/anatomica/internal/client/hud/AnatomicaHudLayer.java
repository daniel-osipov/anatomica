package io.github.danielosipov.anatomica.internal.client.hud;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.client.HudElement;
import io.github.danielosipov.anatomica.api.client.RegisterHudElementsEvent;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.condition.Condition;
import io.github.danielosipov.anatomica.core.condition.ConditionContext;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.hud.HudLayout;
import io.github.danielosipov.anatomica.core.hud.HudPlacement;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.client.AnatomicaClientConfig;
import io.github.danielosipov.anatomica.internal.client.ability.ClientAbilities;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * The owner's HUD (Spec 13): one box with the registered {@link HudElement}s stacked in it. Hidden with F1, for
 * spectators, when disabled in {@code [hud]}, while {@code visible_when} of {@code model/hud.json} fails, and when
 * there is nothing to show.
 */
public final class AnatomicaHudLayer {
    private static final ResourceLocation ID = id("hud");
    private static final int PAD = 3;
    private static final int ELEMENT_GAP = 3;
    /** Width of vanilla's hotbar sprite, centred at the bottom of the screen. */
    private static final int HOTBAR_WIDTH = 182;
    private static final int COLOR_BACKGROUND = 0x80000000;

    private static volatile Map<String, RegisterHudElementsEvent.Registration> elements = Map.of();

    private AnatomicaHudLayer() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, path);
    }

    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.EFFECTS, ID, (g, delta) -> render(g));
    }

    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            Map<ResourceLocation, RegisterHudElementsEvent.Registration> registered = new LinkedHashMap<>();
            RegisterHudElementsEvent registration = new RegisterHudElementsEvent(registered);
            registration.register(id("abilities"), RegisterHudElementsEvent.ABILITIES_WEIGHT, new AbilitiesElement());
            registration.register(id("resources"), RegisterHudElementsEvent.RESOURCES_WEIGHT, new ResourcesElement());
            registration.register(id("notifications"), RegisterHudElementsEvent.NOTIFICATIONS_WEIGHT,
                    HudNotifications.INSTANCE);
            ModLoader.postEventWrapContainerInModOrder(registration);
            Map<String, RegisterHudElementsEvent.Registration> byName = new LinkedHashMap<>();
            registered.forEach((id, element) -> byName.put(id.toString(), element));
            elements = Map.copyOf(byName);
        });
    }

    private static void render(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!AnatomicaClientConfig.HUD_ENABLED.get() || mc.options.hideGui || player == null || player.isSpectator()
                || !allowed(player)) {
            return;
        }
        Optional<BodyView> view = AnatomicaApi.body(player);
        if (view.isEmpty()) {
            return;
        }
        BodyView body = view.get();
        List<HudLayout.Item> items = new ArrayList<>();
        elements.forEach((id, registration) -> {
            if (registration.element().isVisible(body)) {
                items.add(new HudLayout.Item(id, registration.element().width(body), registration.element().height(body),
                        registration.weight()));
            }
        });
        HudLayout.Box box = HudLayout.stack(items, g.guiHeight(), PAD, ELEMENT_GAP);
        if (box.placed().isEmpty()) {
            return;
        }
        // NeoForge's Gui tracks how high the hotbar and the status bars above it reach; they render before this layer.
        int stackHeight = Math.max(mc.gui.leftHeight, mc.gui.rightHeight);
        HudPlacement.Area hotbar = new HudPlacement.Area(g.guiWidth() / 2 - HOTBAR_WIDTH / 2,
                g.guiHeight() - stackHeight, HOTBAR_WIDTH, stackHeight);
        HudPlacement.Position at = HudPlacement.place(AnatomicaClientConfig.HUD_ANCHOR.get(), g.guiWidth(),
                g.guiHeight(), box.width(), box.height(), AnatomicaClientConfig.HUD_OFFSET_X.get(),
                AnatomicaClientConfig.HUD_OFFSET_Y.get(), hotbar);
        g.fill(at.x(), at.y(), at.x() + box.width(), at.y() + box.height(), COLOR_BACKGROUND);
        for (HudLayout.Placed placed : box.placed()) {
            elements.get(placed.id()).element().render(g, body, at.x() + PAD, at.y() + placed.y(),
                    box.width() - 2 * PAD);
        }
    }

    private static boolean allowed(LocalPlayer player) {
        AnatomicaDataPack pack = ClientAbilities.pack();
        Optional<Condition> condition = pack.model(ModelSections.HUD).visibleWhen();
        if (condition.isEmpty()) {
            return true;
        }
        BodyState state = player.getData(BodyAttachments.BODY);
        return condition.get().test(new ConditionContext(AnatomicaRuntime.body().evaluate(player),
                state.implants().values().stream().filter(inst -> pack.implant(inst).isPresent()).toList(), pack::tagsOf,
                Optional.empty(), Optional.empty()));
    }
}
