package io.github.danielosipov.anatomica.spikes;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Spike 4 (client): 1-eye black screen half / both-eyes full-screen black, 1-ear mirrored/Mono
 * sound wrapper, and both-ears complete silence + subtitle suppression.
 */
public final class Spike4DeficitsClient {
    private static final ResourceLocation EYE_OVERLAY_LAYER =
            ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, "eye_overlay");
    private static boolean wasDeaf;

    private Spike4DeficitsClient() {}

    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, EYE_OVERLAY_LAYER, (guiGraphics, deltaTracker) -> {
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player == null || Spike1Legless.isCreativeOrSpectator(player)) {
                return;
            }
            SpikeState state = SpikeState.get(player);
            if (!state.missingLeftEye() && !state.missingRightEye()) {
                return;
            }
            int w = guiGraphics.guiWidth();
            int h = guiGraphics.guiHeight();
            if (state.bothEyesMissing()) {
                guiGraphics.fill(0, 0, w, h, 0xFF000000);
                return;
            }
            int half = w / 2;
            if (state.missingLeftEye()) {
                guiGraphics.fill(0, 0, half, h, 0xFF000000);
            } else {
                guiGraphics.fill(half, 0, w, h, 0xFF000000);
            }
        });
    }

    public static void onRenderGuiLayerPre(RenderGuiLayerEvent.Pre event) {
        if (!event.getName().equals(VanillaGuiLayers.SUBTITLE_OVERLAY)) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null || Spike1Legless.isCreativeOrSpectator(player)) {
            return;
        }
        if (SpikeState.get(player).bothEarsMissing()) {
            event.setCanceled(true);
        }
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        boolean deaf = player != null
                && !Spike1Legless.isCreativeOrSpectator(player)
                && SpikeState.get(player).bothEarsMissing();
        if (deaf && !wasDeaf) {
            mc.getSoundManager().stop();
        }
        wasDeaf = deaf;
    }

    public static void onPlaySound(PlaySoundEvent event) {
        SoundInstance original = event.getSound();
        if (original == null) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null || Spike1Legless.isCreativeOrSpectator(player)) {
            return;
        }
        SpikeState state = SpikeState.get(player);
        if (!state.missingLeftEar() && !state.missingRightEar()) {
            return;
        }
        if (state.bothEarsMissing()) {
            event.setSound(null);
            return;
        }
        if (original instanceof TickableSoundInstance tickable) {
            event.setSound(new DelegatingTickableSound(tickable, player, state));
        } else {
            event.setSound(new DelegatingSound(original, player, state));
        }
    }

    private static class DelegatingSound implements SoundInstance {
        protected final SoundInstance delegate;
        private final Player player;
        private final SpikeState state;

        DelegatingSound(SoundInstance delegate, Player player, SpikeState state) {
            this.delegate = delegate;
            this.player = player;
            this.state = state;
        }

        @Override public ResourceLocation getLocation() { return delegate.getLocation(); }
        @Override @Nullable public WeighedSoundEvents resolve(SoundManager m) { return delegate.resolve(m); }
        @Override public Sound getSound() { return delegate.getSound(); }
        @Override public SoundSource getSource() { return delegate.getSource(); }
        @Override public boolean isLooping() { return delegate.isLooping(); }
        @Override public boolean isRelative() { return delegate.isRelative(); }
        @Override public int getDelay() { return delegate.getDelay(); }
        @Override public boolean canStartSilent() { return delegate.canStartSilent(); }
        @Override public boolean canPlaySound() { return delegate.canPlaySound(); }

        @Override
        public float getPitch() {
            return delegate.getPitch();
        }

        @Override
        public float getVolume() {
            return delegate.getVolume() * 0.85F;
        }

        @Override
        public Attenuation getAttenuation() {
            return delegate.getAttenuation();
        }

        @Override
        public double getX() {
            return adjustedPosition().x;
        }

        @Override
        public double getY() {
            return adjustedPosition().y;
        }

        @Override
        public double getZ() {
            return adjustedPosition().z;
        }

        private Vec3 adjustedPosition() {
            if (delegate.isRelative() || delegate.getAttenuation() == Attenuation.NONE) {
                return new Vec3(delegate.getX(), delegate.getY(), delegate.getZ());
            }
            Vec3 listener = player.position();
            Vec3 soundPos = new Vec3(delegate.getX(), delegate.getY(), delegate.getZ());
            Vec3 delta = soundPos.subtract(listener);
            if (state.monoHearing()) {
                double dist = delta.length();
                Vec3 fwd = player.getLookAngle();
                return listener.add(fwd.scale(dist));
            }
            Vec3 lookHoriz = new Vec3(player.getLookAngle().x, 0.0, player.getLookAngle().z);
            if (lookHoriz.lengthSqr() < 1e-4) {
                return soundPos;
            }
            Vec3 right = new Vec3(-lookHoriz.z, 0.0, lookHoriz.x).normalize();
            double sideDot = delta.dot(right);
            boolean onMissingLeftSide = state.missingLeftEar() && sideDot < 0.0;
            boolean onMissingRightSide = state.missingRightEar() && sideDot > 0.0;
            if (onMissingLeftSide || onMissingRightSide) {
                return soundPos.subtract(right.scale(2.0 * sideDot));
            }
            return soundPos;
        }
    }

    private static final class DelegatingTickableSound extends DelegatingSound implements TickableSoundInstance {
        private final TickableSoundInstance tickable;

        DelegatingTickableSound(TickableSoundInstance delegate, Player player, SpikeState state) {
            super(delegate, player, state);
            this.tickable = delegate;
        }

        @Override
        public boolean isStopped() {
            return tickable.isStopped();
        }

        @Override
        public void tick() {
            tickable.tick();
        }
    }
}
