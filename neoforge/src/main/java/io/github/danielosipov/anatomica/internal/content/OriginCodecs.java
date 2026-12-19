package io.github.danielosipov.anatomica.internal.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * Codecs and conversions for the public {@code anatomica:origin} item component.
 */
public final class OriginCodecs {
    private static final String SELF = "self";
    private static final String PLAYER = "player";
    private static final String MOB = "mob";

    private static final MapCodec<PartOrigin.PlayerOrigin> PLAYER_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            UUIDUtil.CODEC.fieldOf("uuid").forGetter(PartOrigin.PlayerOrigin::playerId),
            Codec.STRING.optionalFieldOf("name").forGetter(PartOrigin.PlayerOrigin::playerName)
    ).apply(i, PartOrigin.PlayerOrigin::new));

    private static final MapCodec<PartOrigin.MobOrigin> MOB_CODEC =
            ResourceLocation.CODEC.fieldOf("entity_type").xmap(PartOrigin.MobOrigin::new, PartOrigin.MobOrigin::entityTypeId);

    /** Unknown kinds (e.g. from a newer Anatomica) decode as errors, so a stack is dropped rather than crashing. */
    public static final Codec<PartOrigin> CODEC = Codec.STRING.partialDispatch(
            "type",
            origin -> DataResult.success(kind(origin)),
            kind -> switch (kind) {
                case SELF -> DataResult.success(MapCodec.unit(PartOrigin.SELF));
                case PLAYER -> DataResult.success(PLAYER_CODEC);
                case MOB -> DataResult.success(MOB_CODEC);
                default -> DataResult.error(() -> "Unknown origin type '" + kind + "'");
            });

    public static final StreamCodec<ByteBuf, PartOrigin> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    private OriginCodecs() {}

    private static String kind(PartOrigin origin) {
        return switch (origin) {
            case PartOrigin.Self ignored -> SELF;
            case PartOrigin.PlayerOrigin ignored -> PLAYER;
            case PartOrigin.MobOrigin ignored -> MOB;
        };
    }

    public static PartOrigin toApi(OriginRecord origin) {
        return switch (origin) {
            case OriginRecord.Self ignored -> PartOrigin.SELF;
            case OriginRecord.Player(var uuid, var name) -> new PartOrigin.PlayerOrigin(uuid, name);
            case OriginRecord.Mob(var entityTypeId) -> new PartOrigin.MobOrigin(IdConvert.toMc(entityTypeId));
        };
    }

    public static OriginRecord toCore(PartOrigin origin) {
        return switch (origin) {
            case PartOrigin.Self ignored -> OriginRecord.SELF;
            case PartOrigin.PlayerOrigin(var uuid, var name) -> new OriginRecord.Player(uuid, name);
            case PartOrigin.MobOrigin(var entityTypeId) -> new OriginRecord.Mob(IdConvert.toCore(entityTypeId));
        };
    }
}
