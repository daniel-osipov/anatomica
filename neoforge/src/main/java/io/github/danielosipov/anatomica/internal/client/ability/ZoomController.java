package io.github.danielosipov.anatomica.internal.client.ability;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.data.ViewConfig;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.view.ZoomMath;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Applies {@code anatomica:fov} and runs {@code anatomica:zoom} (Spec 8.1, Spike 19), on the client alone. At most one
 * zoom is active.
 */
public final class ZoomController {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "zoom");
    private static final ResourceLocation SCOPE =
            ResourceLocation.withDefaultNamespace("textures/misc/spyglass_scope.png");
    private static final int BLACK = 0xFF000000;
    private static final int OPAQUE = 0xFF;
    private static final int ALPHA_SHIFT = 24;

    /**
     * @param held the key that keeps it active; empty until switched off
     * @param age ticks since it started, for the overlay to fade in
     */
    private record Active(UUID instanceId, AnatomicaId id, EffectBlock.Zoom zoom, Optional<Hotkey> held, int level,
            int age) {
        Active withLevel(int newLevel) {
            return new Active(instanceId, id, zoom, held, newLevel, age);
        }

        Active aged() {
            return new Active(instanceId, id, zoom, held, level, age + 1);
        }
    }

    private static Active active;
    private static ZoomMath.Transition transition = ZoomMath.Transition.at(1.0);

    private ZoomController() {}

    public static boolean isActive(UUID instanceId, AnatomicaId id) {
        return active != null && active.instanceId().equals(instanceId) && active.id().equals(id);
    }

    /**
     * The hotkey of all {@code zooms} was pressed. Only one zoom can run, so they act as one: the press ends a running
     * toggle among them, or starts the first usable one.
     */
    static void press(List<ClientAbilities.Entry> zooms) {
        if (zooms.stream().anyMatch(zoom -> zoom.zoom().orElseThrow().toggle()
                && isActive(zoom.instanceId(), zoom.id()))) {
            stop();
            return;
        }
        for (ClientAbilities.Entry zoom : zooms) {
            if (start(zoom, zoom.zoom().orElseThrow().toggle() ? Optional.empty() : zoom.hotkey())) {
                return;
            }
        }
    }

    /** Switches it; from the radial menu this is also how a held zoom works, as no key is held there. */
    static void toggle(ClientAbilities.Entry entry) {
        if (isActive(entry.instanceId(), entry.id())) {
            stop();
        } else {
            start(entry, Optional.empty());
        }
    }

    /** @return whether it can be used now */
    private static boolean start(ClientAbilities.Entry entry, Optional<Hotkey> held) {
        EffectBlock.Zoom zoom = entry.zoom().orElseThrow();
        boolean running = isActive(entry.instanceId(), entry.id());
        Active next = new Active(entry.instanceId(), entry.id(), zoom, held, running ? active.level() : 0,
                running ? active.age() : 0);
        if (!usable(next)) {
            return false;
        }
        active = next;
        if (!running) {
            move(zoom.levels().getFirst());
            play(zoom.soundIn());
        }
        return true;
    }

    private static void stop() {
        Active stopped = active;
        move(1.0);
        active = null;
        play(stopped.zoom().soundOut());
    }

    /** Ends everything at once and silently, for a new player or world. */
    public static void reset() {
        active = null;
        transition = ZoomMath.Transition.at(1.0);
    }

    private static void move(double target) {
        transition = transition.towards(target, transitionTicks(active.zoom()));
    }

    private static int transitionTicks(EffectBlock.Zoom zoom) {
        return zoom.transitionTicks().orElse(config().zoomTransitionTicks());
    }

    private static ViewConfig config() {
        return ClientAbilities.pack().model(ModelSections.VIEW);
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            reset();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        transition = transition.tick();
        if (active == null) {
            return;
        }
        // A screen may keep the release of the key to itself, so the key itself is asked.
        boolean released = active.held().isPresent()
                && (mc.screen != null || !ClientKeys.isDown(active.held().get()));
        if (released || !usable(active)) {
            stop();
        } else {
            active = active.aged();
        }
    }

    private static boolean usable(Active zoom) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        return player != null && player.isAlive() && !player.isSpectator() && mc.getCameraEntity() == player
                && (!zoom.zoom().firstPersonOnly() || mc.options.getCameraType().isFirstPerson())
                && ClientAbilities.view(player).zoom(zoom.instanceId(), zoom.id()).isPresent();
    }

    /** @return whether the wheel changes zoom levels now, so the hotbar must not move */
    static boolean onScroll(int steps) {
        if (active == null || !active.zoom().scroll() || active.zoom().levels().size() < 2) {
            return false;
        }
        int level = ZoomMath.step(active.level(), active.zoom().levels().size(), steps);
        if (level != active.level()) {
            active = active.withLevel(level);
            move(active.zoom().levels().get(level));
        }
        return true;
    }

    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        // The hand is drawn with its own FOV, which must not zoom.
        if (event.usedConfiguredFov()) {
            event.setFOV(event.getFOV() * transition.value(event.getPartialTick()));
        }
    }

    public static void onComputeFovModifier(ComputeFovModifierEvent event) {
        if (event.getPlayer() instanceof LocalPlayer player) {
            double scale = Minecraft.getInstance().options.fovEffectScale().get();
            event.setNewFovModifier((float) (event.getNewFovModifier()
                    * Mth.lerp(scale, 1.0, ClientAbilities.view(player).fov())));
        }
    }

    public static void onPlayerTurn(CalculatePlayerTurnEvent event) {
        double scale = Optional.ofNullable(active).flatMap(a -> a.zoom().sensitivity()).orElse(transition.value(0.0));
        if (scale != 1.0) {
            event.setMouseSensitivity(ZoomMath.sensitivity(event.getMouseSensitivity(), scale));
        }
    }

    public static void onRenderHand(RenderHandEvent event) {
        if (active != null && active.zoom().hideHand()) {
            event.setCanceled(true);
        }
    }

    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, LAYER, ZoomController::renderOverlay);
    }

    private static void renderOverlay(GuiGraphics g, DeltaTracker delta) {
        if (active == null || !Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
            return;
        }
        switch (active.zoom().overlay()) {
            case NONE -> { }
            case VIGNETTE -> {
                float ticks = transitionTicks(active.zoom());
                float strength = ticks <= 0.0F ? 1.0F
                        : Math.min(1.0F, (active.age() + delta.getGameTimeDeltaPartialTick(true)) / ticks);
                vignette(g, strength);
            }
            case SPYGLASS -> spyglass(g);
        }
    }

    private static void vignette(GuiGraphics g, float strength) {
        ViewConfig config = config();
        int edge = (int) (OPAQUE * config.vignetteAlpha() * strength) << ALPHA_SHIFT;
        int w = g.guiWidth();
        int h = g.guiHeight();
        int reach = (int) (Math.min(w, h) * config.vignetteCoverage());
        g.fillGradient(0, 0, w, reach, edge, 0);
        g.fillGradient(0, h - reach, w, h, 0, edge);
        // fillGradient only runs downwards, so the sides are the same gradient turned by 90 degrees.
        g.pose().pushPose();
        g.pose().mulPose(Axis.ZP.rotationDegrees(-90.0F));
        g.fillGradient(-h, 0, 0, reach, edge, 0);
        g.fillGradient(-h, w - reach, 0, w, 0, edge);
        g.pose().popPose();
    }

    /** Vanilla's spyglass scope with black bars around it. */
    private static void spyglass(GuiGraphics g) {
        int size = Math.min(g.guiWidth(), g.guiHeight());
        int x = (g.guiWidth() - size) / 2;
        int y = (g.guiHeight() - size) / 2;
        RenderSystem.enableBlend();
        g.blit(SCOPE, x, y, 0.0F, 0.0F, size, size, size, size);
        RenderSystem.disableBlend();
        g.fill(0, 0, g.guiWidth(), y, BLACK);
        g.fill(0, y + size, g.guiWidth(), g.guiHeight(), BLACK);
        g.fill(0, y, x, y + size, BLACK);
        g.fill(x + size, y, g.guiWidth(), y + size, BLACK);
    }

    private static void play(Optional<AnatomicaId> sound) {
        sound.ifPresent(id -> Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                SoundEvent.createVariableRangeEvent(IdConvert.toMc(id)), 1.0F)));
    }
}
