package io.github.danielosipov.anatomica.internal.client;

import io.github.danielosipov.anatomica.core.deficit.DeficitConsequence.Side;
import javax.annotation.Nullable;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * A sound heard with one ear (Spike 4). One-sided mode mirrors sounds from the missing side onto the hearing side;
 * mono mode plays every positioned sound straight ahead at its distance. Both scale the volume.
 */
class OneEarSound implements SoundInstance {
    /** Below this squared horizontal look length (looking straight up or down) there is no left or right. */
    private static final double MIN_LOOK_SQR = 1.0E-4;

    private final SoundInstance delegate;
    private final Player listener;
    private final Side missing;
    private final boolean mono;
    private final float volumeFactor;

    OneEarSound(SoundInstance delegate, Player listener, Side missing, boolean mono, float volumeFactor) {
        this.delegate = delegate;
        this.listener = listener;
        this.missing = missing;
        this.mono = mono;
        this.volumeFactor = volumeFactor;
    }

    @Override public ResourceLocation getLocation() { return delegate.getLocation(); }
    @Override @Nullable public WeighedSoundEvents resolve(SoundManager manager) { return delegate.resolve(manager); }
    @Override public Sound getSound() { return delegate.getSound(); }
    @Override public SoundSource getSource() { return delegate.getSource(); }
    @Override public boolean isLooping() { return delegate.isLooping(); }
    @Override public boolean isRelative() { return delegate.isRelative(); }
    @Override public int getDelay() { return delegate.getDelay(); }
    @Override public boolean canStartSilent() { return delegate.canStartSilent(); }
    @Override public boolean canPlaySound() { return delegate.canPlaySound(); }
    @Override public float getPitch() { return delegate.getPitch(); }
    @Override public Attenuation getAttenuation() { return delegate.getAttenuation(); }

    @Override
    public float getVolume() {
        return delegate.getVolume() * volumeFactor;
    }

    @Override
    public double getX() {
        return position().x;
    }

    @Override
    public double getY() {
        return position().y;
    }

    @Override
    public double getZ() {
        return position().z;
    }

    private Vec3 position() {
        Vec3 source = new Vec3(delegate.getX(), delegate.getY(), delegate.getZ());
        if (delegate.isRelative() || delegate.getAttenuation() == Attenuation.NONE) {
            return source;
        }
        Vec3 ear = listener.position();
        Vec3 delta = source.subtract(ear);
        if (mono) {
            return ear.add(listener.getLookAngle().scale(delta.length()));
        }
        Vec3 look = new Vec3(listener.getLookAngle().x, 0.0, listener.getLookAngle().z);
        if (look.lengthSqr() < MIN_LOOK_SQR) {
            return source;
        }
        Vec3 right = new Vec3(-look.z, 0.0, look.x).normalize();
        double side = delta.dot(right);
        boolean fromMissingSide = missing == Side.LEFT ? side < 0.0 : side > 0.0;
        // Reflect across the listener's forward plane onto the hearing side.
        return fromMissingSide ? source.subtract(right.scale(2.0 * side)) : source;
    }

    /** Keeps ticking sounds (minecarts, music) alive. */
    static final class Tickable extends OneEarSound implements TickableSoundInstance {
        private final TickableSoundInstance tickable;

        Tickable(TickableSoundInstance delegate, Player listener, Side missing, boolean mono, float volumeFactor) {
            super(delegate, listener, missing, mono, volumeFactor);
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
