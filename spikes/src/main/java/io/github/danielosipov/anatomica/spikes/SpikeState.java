package io.github.danielosipov.anatomica.spikes;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Shared synced state attachment for Spikes 1–5.
 */
public record SpikeState(
        boolean missingLeftArm,
        boolean missingRightArm,
        boolean missingLeftLeg,
        boolean missingRightLeg,
        boolean missingLeftEye,
        boolean missingRightEye,
        boolean missingLeftEar,
        boolean missingRightEar,
        boolean monoHearing,
        boolean missingDigestion,
        Optional<UUID> foreignArmOwner,
        Optional<String> foreignArmName,
        boolean foreignArmSlim,
        boolean foreignArmRight,
        HumanoidArm preferredMainArm
) {
    public static final SpikeState DEFAULT = new SpikeState(
            false, false, false, false,
            false, false, false, false, false,
            false,
            Optional.empty(), Optional.empty(), false, false,
            HumanoidArm.RIGHT
    );

    public static final Codec<SpikeState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("missing_left_arm", false).forGetter(SpikeState::missingLeftArm),
            Codec.BOOL.optionalFieldOf("missing_right_arm", false).forGetter(SpikeState::missingRightArm),
            Codec.BOOL.optionalFieldOf("missing_left_leg", false).forGetter(SpikeState::missingLeftLeg),
            Codec.BOOL.optionalFieldOf("missing_right_leg", false).forGetter(SpikeState::missingRightLeg),
            Codec.BOOL.optionalFieldOf("missing_left_eye", false).forGetter(SpikeState::missingLeftEye),
            Codec.BOOL.optionalFieldOf("missing_right_eye", false).forGetter(SpikeState::missingRightEye),
            Codec.BOOL.optionalFieldOf("missing_left_ear", false).forGetter(SpikeState::missingLeftEar),
            Codec.BOOL.optionalFieldOf("missing_right_ear", false).forGetter(SpikeState::missingRightEar),
            Codec.BOOL.optionalFieldOf("mono_hearing", false).forGetter(SpikeState::monoHearing),
            Codec.BOOL.optionalFieldOf("missing_digestion", false).forGetter(SpikeState::missingDigestion),
            UUIDUtil.CODEC.optionalFieldOf("foreign_arm_owner").forGetter(SpikeState::foreignArmOwner),
            Codec.STRING.optionalFieldOf("foreign_arm_name").forGetter(SpikeState::foreignArmName),
            Codec.BOOL.optionalFieldOf("foreign_arm_slim", false).forGetter(SpikeState::foreignArmSlim),
            Codec.BOOL.optionalFieldOf("foreign_arm_right", false).forGetter(SpikeState::foreignArmRight),
            Codec.STRING.xmap(
                    s -> "left".equalsIgnoreCase(s) ? HumanoidArm.LEFT : HumanoidArm.RIGHT,
                    arm -> arm == HumanoidArm.LEFT ? "left" : "right"
            ).optionalFieldOf("preferred_main_arm", HumanoidArm.RIGHT).forGetter(SpikeState::preferredMainArm)
    ).apply(instance, SpikeState::new));

    private static final StreamCodec<ByteBuf, Integer> FLAGS_CODEC = ByteBufCodecs.VAR_INT;

    public static final StreamCodec<ByteBuf, SpikeState> STREAM_CODEC = StreamCodec.composite(
            FLAGS_CODEC, SpikeState::packFlags,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), SpikeState::foreignArmOwner,
            ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), SpikeState::foreignArmName,
            SpikeState::unpack
    );

    private int packFlags() {
        int f = 0;
        if (missingLeftArm) f |= 1;
        if (missingRightArm) f |= 1 << 1;
        if (missingLeftLeg) f |= 1 << 2;
        if (missingRightLeg) f |= 1 << 3;
        if (missingLeftEye) f |= 1 << 4;
        if (missingRightEye) f |= 1 << 5;
        if (missingLeftEar) f |= 1 << 6;
        if (missingRightEar) f |= 1 << 7;
        if (monoHearing) f |= 1 << 8;
        if (missingDigestion) f |= 1 << 9;
        if (foreignArmSlim) f |= 1 << 10;
        if (preferredMainArm == HumanoidArm.LEFT) f |= 1 << 11;
        if (foreignArmRight) f |= 1 << 12;
        return f;
    }

    private static SpikeState unpack(int f, Optional<UUID> owner, Optional<String> name) {
        return new SpikeState(
                (f & 1) != 0,
                (f & (1 << 1)) != 0,
                (f & (1 << 2)) != 0,
                (f & (1 << 3)) != 0,
                (f & (1 << 4)) != 0,
                (f & (1 << 5)) != 0,
                (f & (1 << 6)) != 0,
                (f & (1 << 7)) != 0,
                (f & (1 << 8)) != 0,
                (f & (1 << 9)) != 0,
                owner,
                name,
                (f & (1 << 10)) != 0,
                (f & (1 << 12)) != 0,
                (f & (1 << 11)) != 0 ? HumanoidArm.LEFT : HumanoidArm.RIGHT
        );
    }

    public boolean bothLegsMissing() {
        return missingLeftLeg && missingRightLeg;
    }

    public boolean bothArmsMissing() {
        return missingLeftArm && missingRightArm;
    }

    public boolean exactlyOneArmMissing() {
        return missingLeftArm ^ missingRightArm;
    }

    public boolean bothEyesMissing() {
        return missingLeftEye && missingRightEye;
    }

    public boolean bothEarsMissing() {
        return missingLeftEar && missingRightEar;
    }

    public boolean hasForeignArmOn(HumanoidArm arm) {
        if (foreignArmOwner.isEmpty()) {
            return false;
        }
        return arm == HumanoidArm.RIGHT ? (foreignArmRight && !missingRightArm) : (!foreignArmRight && !missingLeftArm);
    }

    public int missingPartsMask() {
        int mask = 0;
        if (missingLeftArm) mask |= 1;
        if (missingRightArm) mask |= 1 << 1;
        if (missingLeftLeg) mask |= 1 << 2;
        if (missingRightLeg) mask |= 1 << 3;
        return mask;
    }

    public SpikeState withArms(boolean left, boolean right) {
        return new SpikeState(left, right, missingLeftLeg, missingRightLeg, missingLeftEye, missingRightEye,
                missingLeftEar, missingRightEar, monoHearing, missingDigestion,
                foreignArmOwner, foreignArmName, foreignArmSlim, foreignArmRight, preferredMainArm);
    }

    public SpikeState withLegs(boolean left, boolean right) {
        return new SpikeState(missingLeftArm, missingRightArm, left, right, missingLeftEye, missingRightEye,
                missingLeftEar, missingRightEar, monoHearing, missingDigestion,
                foreignArmOwner, foreignArmName, foreignArmSlim, foreignArmRight, preferredMainArm);
    }

    public SpikeState withEyes(boolean left, boolean right) {
        return new SpikeState(missingLeftArm, missingRightArm, missingLeftLeg, missingRightLeg, left, right,
                missingLeftEar, missingRightEar, monoHearing, missingDigestion,
                foreignArmOwner, foreignArmName, foreignArmSlim, foreignArmRight, preferredMainArm);
    }

    public SpikeState withEars(boolean left, boolean right, boolean mono) {
        return new SpikeState(missingLeftArm, missingRightArm, missingLeftLeg, missingRightLeg, missingLeftEye, missingRightEye,
                left, right, mono, missingDigestion,
                foreignArmOwner, foreignArmName, foreignArmSlim, foreignArmRight, preferredMainArm);
    }

    public SpikeState withDigestionMissing(boolean missing) {
        return new SpikeState(missingLeftArm, missingRightArm, missingLeftLeg, missingRightLeg, missingLeftEye, missingRightEye,
                missingLeftEar, missingRightEar, monoHearing, missing,
                foreignArmOwner, foreignArmName, foreignArmSlim, foreignArmRight, preferredMainArm);
    }

    public SpikeState withForeignArm(Optional<UUID> owner, Optional<String> name, boolean slim, boolean right) {
        return new SpikeState(missingLeftArm, missingRightArm, missingLeftLeg, missingRightLeg, missingLeftEye, missingRightEye,
                missingLeftEar, missingRightEar, monoHearing, missingDigestion,
                owner, name, slim, right, preferredMainArm);
    }

    public SpikeState withPreferredMainArm(HumanoidArm arm) {
        return new SpikeState(missingLeftArm, missingRightArm, missingLeftLeg, missingRightLeg, missingLeftEye, missingRightEye,
                missingLeftEar, missingRightEar, monoHearing, missingDigestion,
                foreignArmOwner, foreignArmName, foreignArmSlim, foreignArmRight, arm);
    }

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, AnatomicaSpikesMod.MOD_ID);

    public static final Supplier<AttachmentType<SpikeState>> ATTACHMENT = ATTACHMENTS.register("state",
            () -> AttachmentType.builder(() -> DEFAULT).serialize(CODEC).copyOnDeath().build());

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    public static SpikeState get(Player player) {
        return player.getData(ATTACHMENT);
    }

    public static void setAndSync(Player player, SpikeState newState) {
        player.setData(ATTACHMENT, newState);
        Spike1Legless.reconcile(player, newState);
        Spike4Deficits.reconcileMainArm(player, newState);
        player.refreshDimensions();
        if (player instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(serverPlayer, new SpikeStatePayload(serverPlayer.getId(), newState));
        }
    }
}
