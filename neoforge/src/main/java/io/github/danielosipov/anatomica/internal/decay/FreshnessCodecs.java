package io.github.danielosipov.anatomica.internal.decay;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.danielosipov.anatomica.api.decay.Freshness;
import io.github.danielosipov.anatomica.core.decay.FreshnessState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Codecs for the public {@code anatomica:freshness} component and conversions to the core math.
 */
public final class FreshnessCodecs {
    private static final Codec<Long> REMAINING = Codec.LONG.validate(v -> v >= 0L
            ? DataResult.success(v)
            : DataResult.error(() -> "remaining_ticks must be >= 0, was " + v));
    private static final Codec<Double> RATE = Codec.DOUBLE.validate(v -> Double.isFinite(v) && v >= 0.0
            ? DataResult.success(v)
            : DataResult.error(() -> "decay_rate must be finite and >= 0, was " + v));

    /** Invalid values (e.g. hand-edited NBT) decode as errors so the component is dropped, never thrown. */
    public static final Codec<Freshness> CODEC = RecordCodecBuilder.create(i -> i.group(
            REMAINING.fieldOf("remaining_ticks").forGetter(Freshness::remainingTicks),
            RATE.fieldOf("decay_rate").forGetter(Freshness::decayRate),
            Codec.LONG.fieldOf("last_updated").forGetter(Freshness::lastUpdated),
            Codec.BOOL.optionalFieldOf("stay_spoiled", false).forGetter(Freshness::staySpoiled)
    ).apply(i, Freshness::new));

    public static final StreamCodec<ByteBuf, Freshness> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, Freshness::remainingTicks,
            ByteBufCodecs.DOUBLE, Freshness::decayRate,
            ByteBufCodecs.VAR_LONG, Freshness::lastUpdated,
            ByteBufCodecs.BOOL, Freshness::staySpoiled,
            Freshness::new);

    private FreshnessCodecs() {}

    public static FreshnessState toCore(Freshness f) {
        return new FreshnessState(f.remainingTicks(), f.decayRate(), f.lastUpdated(), f.staySpoiled());
    }

    public static Freshness toApi(FreshnessState f) {
        return new Freshness(f.remainingTicks(), f.decayRate(), f.lastUpdated(), f.staySpoiled());
    }
}
