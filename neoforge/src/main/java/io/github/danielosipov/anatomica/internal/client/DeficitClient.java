package io.github.danielosipov.anatomica.internal.client;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.data.HearingConfig;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.data.SightConfig;
import io.github.danielosipov.anatomica.core.data.WarningConfig;
import io.github.danielosipov.anatomica.core.deficit.DeficitConsequence.Side;
import io.github.danielosipov.anatomica.core.deficit.DeficitProfile;
import io.github.danielosipov.anatomica.core.deficit.GraceTimers;
import io.github.danielosipov.anatomica.core.view.SightCover;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.deficit.DeficitAccess;
import io.github.danielosipov.anatomica.internal.network.DeficitPayloads;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.Collections;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Client side of deficits (Spec 9.6, 9.7, Spike 4): screen halves for lost or covered sight, one-sided, mono or no hearing, and
 * the vital grace warning. Everything but covers reads {@link DeficitAccess#enforced}, so Creative and Spectator are unaffected.
 */
public final class DeficitClient {
    private static final ResourceLocation SIGHT_LAYER = ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "sight");
    private static final ResourceLocation GRACE_LAYER = ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "grace");
    private static final int OPAQUE = 0xFF000000;
    private static final int ALPHA_SHIFT = 24;
    private static final int MAX_ALPHA = 0xFF;

    private static boolean wasDeaf;

    private DeficitClient() {}

    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, SIGHT_LAYER, (g, delta) -> renderSight(g));
        event.registerAbove(SIGHT_LAYER, GRACE_LAYER, (g, delta) -> renderGraceVignette(g));
    }

    private static DeficitProfile profile() {
        Player player = Minecraft.getInstance().player;
        return player == null ? DeficitProfile.NONE : DeficitAccess.enforced(player);
    }

    private static void renderSight(GuiGraphics g) {
        Player player = Minecraft.getInstance().player;
        if (player == null || Minecraft.getInstance().options.hideGui) {
            return;
        }
        SightCover cover = DeficitAccess.sight(player);
        if (cover.isBlind()) {
            g.fill(0, 0, g.guiWidth(), g.guiHeight(), OPAQUE);
            return;
        }
        cover.left().ifPresent(dark -> renderHalf(g, dark, true));
        cover.right().ifPresent(dark -> renderHalf(g, dark, false));
    }

    private static void renderHalf(GuiGraphics g, SightConfig dark, boolean left) {
        int w = g.guiWidth();
        int h = g.guiHeight();
        int covered = (int) (w * dark.coverage());
        int soft = (int) (w * dark.softEdge());
        if (left) {
            g.fill(0, 0, covered, h, OPAQUE);
        } else {
            g.fill(w - covered, 0, w, h, OPAQUE);
        }
        for (int i = 0; i < soft; i++) {
            int alpha = MAX_ALPHA * (soft - i) / soft;
            int x = left ? covered + i : w - covered - i - 1;
            g.fill(x, 0, x + 1, h, alpha << ALPHA_SHIFT);
        }
    }

    private static void renderGraceVignette(GuiGraphics g) {
        Player player = Minecraft.getInstance().player;
        if (player == null || Minecraft.getInstance().options.hideGui
                || player.getData(BodyAttachments.BODY).graceTimers().isEmpty()
                || DeficitAccess.suspended(player) || !AnatomicaClientConfig.GRACE_VIGNETTE.get()) {
            return;
        }
        WarningConfig config = AnatomicaRuntime.body().dataPack(true).model(ModelSections.WARNING);
        float phase = (player.tickCount % config.vignettePulseTicks()) / (float) config.vignettePulseTicks();
        double pulse = (1.0 - Mth.cos(phase * Mth.TWO_PI)) / 2.0;
        int alpha = (int) (MAX_ALPHA * config.vignetteMaxAlpha() * pulse);
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), (alpha << ALPHA_SHIFT) | (config.vignetteColor() & 0xFFFFFF));
    }

    /** Deafness silences the subtitles too. */
    public static void onRenderGuiLayerPre(RenderGuiLayerEvent.Pre event) {
        if (event.getName().equals(VanillaGuiLayers.SUBTITLE_OVERLAY) && profile().hearingLost(Side.BOTH)) {
            event.setCanceled(true);
        }
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean deaf = profile().hearingLost(Side.BOTH);
        if (deaf && !wasDeaf) {
            mc.getSoundManager().stop();
        }
        wasDeaf = deaf;
        tickGraceWarning(mc);
    }

    /**
     * The server syncs timers only when they start or stop; the client counts its own body down between syncs, so
     * {@code BodyView.graceTimers()} is right on both sides.
     */
    private static void tickGraceWarning(Minecraft mc) {
        Player player = mc.player;
        if (player == null || mc.isPaused() || DeficitAccess.suspended(player)) {
            return;
        }
        BodyState state = player.getData(BodyAttachments.BODY);
        if (state.graceTimers().isEmpty()) {
            return;
        }
        Map<AnatomicaId, Integer> timers = GraceTimers.countDown(state.graceTimers());
        player.setData(BodyAttachments.BODY, state.withGraceTimers(timers));
        int seconds = Mth.ceil(Collections.min(timers.values()) / (float) SharedConstants.TICKS_PER_SECOND);
        mc.gui.setOverlayMessage(Component.translatableWithFallback("anatomica.grace.warning",
                "Vital failure in %s s", seconds), false);
    }

    public static void onPlaySound(PlaySoundEvent event) {
        SoundInstance original = event.getSound();
        Player player = Minecraft.getInstance().player;
        if (original == null || player == null) {
            return;
        }
        DeficitProfile profile = profile();
        if (profile.hearingLoss().isEmpty()) {
            return;
        }
        if (profile.hearingLost(Side.BOTH)) {
            event.setSound(null);
            return;
        }
        HearingConfig config = AnatomicaRuntime.body().dataPack(true).model(ModelSections.HEARING);
        boolean mono = AnatomicaClientConfig.HEARING_MODE.get() == AnatomicaClientConfig.HearingMode.MONO;
        Side missing = profile.hearingLost(Side.LEFT) ? Side.LEFT : Side.RIGHT;
        float volume = (float) (mono ? config.monoVolume() : config.oneSidedVolume());
        event.setSound(original instanceof TickableSoundInstance tickable
                ? new OneEarSound.Tickable(tickable, player, missing, mono, volume)
                : new OneEarSound(original, player, missing, mono, volume));
    }

    /** Sends the {@code auto_main_arm} setting when joining a server and whenever the client config changes. */
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        sendAutoMainArm();
    }

    public static void onConfigReloading(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == AnatomicaClientConfig.SPEC) {
            sendAutoMainArm();
        }
    }

    private static void sendAutoMainArm() {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            AbilityClientInput.send(connection, new DeficitPayloads.AutoMainArm(AnatomicaClientConfig.AUTO_MAIN_ARM.get()));
        }
    }
}
