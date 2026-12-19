package io.github.danielosipov.anatomica.spikes;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Manual playtest commands for Spikes 1–5 under {@code /anatomica_spike}.
 */
public final class SpikeCommands {
    private static final ResourceLocation SCALE_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, "spike_scale");

    private SpikeCommands() {}

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("anatomica_spike")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("reset").executes(ctx -> reset(ctx.getSource())))
                .then(Commands.literal("fresh").then(Commands.argument("ticks", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            Spike12Decay.attach(p.getMainHandItem(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "ticks"),
                                    p.level().getGameTime(), false);
                            return 1;
                        })))
                .then(Commands.literal("cool").then(Commands.argument("rate", com.mojang.brigadier.arguments.FloatArgumentType.floatArg(0F))
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            Spike12Decay.setDecayRate(p.getMainHandItem(), com.mojang.brigadier.arguments.FloatArgumentType.getFloat(ctx, "rate"),
                                    p.level().getGameTime());
                            return 1;
                        })))
                .then(Commands.literal("legs")
                        .then(Commands.literal("none").executes(ctx -> setLegs(ctx.getSource(), false, false)))
                        .then(Commands.literal("one").executes(ctx -> setLegs(ctx.getSource(), true, false)))
                        .then(Commands.literal("both").executes(ctx -> setLegs(ctx.getSource(), true, true))))
                .then(Commands.literal("arms")
                        .then(Commands.literal("none").executes(ctx -> setArms(ctx.getSource(), false, false)))
                        .then(Commands.literal("left").executes(ctx -> setArms(ctx.getSource(), true, false)))
                        .then(Commands.literal("right").executes(ctx -> setArms(ctx.getSource(), false, true)))
                        .then(Commands.literal("both").executes(ctx -> setArms(ctx.getSource(), true, true))))
                .then(Commands.literal("eyes")
                        .then(Commands.literal("none").executes(ctx -> setEyes(ctx.getSource(), false, false)))
                        .then(Commands.literal("left").executes(ctx -> setEyes(ctx.getSource(), true, false)))
                        .then(Commands.literal("right").executes(ctx -> setEyes(ctx.getSource(), false, true)))
                        .then(Commands.literal("both").executes(ctx -> setEyes(ctx.getSource(), true, true))))
                .then(Commands.literal("ears")
                        .then(Commands.literal("none").executes(ctx -> setEars(ctx.getSource(), false, false, false)))
                        .then(Commands.literal("left_sided").executes(ctx -> setEars(ctx.getSource(), true, false, false)))
                        .then(Commands.literal("right_sided").executes(ctx -> setEars(ctx.getSource(), false, true, false)))
                        .then(Commands.literal("left_mono").executes(ctx -> setEars(ctx.getSource(), true, false, true)))
                        .then(Commands.literal("both").executes(ctx -> setEars(ctx.getSource(), true, true, false))))
                .then(Commands.literal("sound_test").executes(ctx -> soundTest(ctx.getSource())))
                .then(Commands.literal("digestion")
                        .then(Commands.literal("natural").executes(ctx -> setDigestion(ctx.getSource(), false)))
                        .then(Commands.literal("missing").executes(ctx -> setDigestion(ctx.getSource(), true))))
                .then(Commands.literal("foreign_arm")
                        .then(Commands.literal("clear").executes(ctx -> clearForeignArm(ctx.getSource())))
                        .then(Commands.literal("left").then(foreignArmArgs(false)))
                        .then(Commands.literal("right").then(foreignArmArgs(true))))
                .then(Commands.literal("corpse")
                        .then(Commands.literal("spawn").executes(ctx -> spawnCorpse(ctx.getSource())))
                        .then(Commands.literal("clear").executes(ctx -> clearCorpses(ctx.getSource()))))
                .then(Commands.literal("scale")
                        .then(Commands.argument("value", DoubleArgumentType.doubleArg(0.25, 4.0))
                                .executes(ctx -> setScale(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "value"))))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> foreignArmArgs(boolean right) {
        return Commands.argument("uuid", StringArgumentType.word())
                .then(Commands.argument("name", StringArgumentType.word())
                        .then(Commands.literal("slim").executes(ctx -> setForeignArm(ctx.getSource(),
                                StringArgumentType.getString(ctx, "uuid"),
                                StringArgumentType.getString(ctx, "name"), true, right)))
                        .then(Commands.literal("wide").executes(ctx -> setForeignArm(ctx.getSource(),
                                StringArgumentType.getString(ctx, "uuid"),
                                StringArgumentType.getString(ctx, "name"), false, right))));
    }

    private static void warnIfCreativeOrSpectator(CommandSourceStack src, ServerPlayer player) {
        if (Spike1Legless.isCreativeOrSpectator(player)) {
            src.sendSuccess(() -> Component.literal(
                    "Note: deficits are suspended in Creative/Spectator — switch to /gamemode survival to test."), false);
        }
    }

    private static int reset(CommandSourceStack src) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        var scaleAttr = player.getAttribute(Attributes.SCALE);
        if (scaleAttr != null) {
            scaleAttr.removeModifier(SCALE_MODIFIER_ID);
        }
        SpikeState current = SpikeState.get(player);
        SpikeState.setAndSync(player, SpikeState.DEFAULT.withPreferredMainArm(current.preferredMainArm()));
        src.sendSuccess(() -> Component.literal("Reset spike state"), false);
        return 1;
    }

    private static int setLegs(CommandSourceStack src, boolean left, boolean right)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        SpikeState.setAndSync(player, SpikeState.get(player).withLegs(left, right));
        src.sendSuccess(() -> Component.literal("Legs missing: left=" + left + ", right=" + right), false);
        if (left || right) warnIfCreativeOrSpectator(src, player);
        return 1;
    }

    private static int setArms(CommandSourceStack src, boolean left, boolean right)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        SpikeState.setAndSync(player, SpikeState.get(player).withArms(left, right));
        src.sendSuccess(() -> Component.literal("Arms missing: left=" + left + ", right=" + right), false);
        if (left || right) warnIfCreativeOrSpectator(src, player);
        return 1;
    }

    private static int setEyes(CommandSourceStack src, boolean left, boolean right)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        SpikeState.setAndSync(player, SpikeState.get(player).withEyes(left, right));
        src.sendSuccess(() -> Component.literal("Eyes missing: left=" + left + ", right=" + right), false);
        if (left || right) warnIfCreativeOrSpectator(src, player);
        return 1;
    }

    private static int setEars(CommandSourceStack src, boolean left, boolean right, boolean mono)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        SpikeState.setAndSync(player, SpikeState.get(player).withEars(left, right, mono));
        src.sendSuccess(() -> Component.literal("Ears missing: left=" + left + ", right=" + right + ", mono=" + mono), false);
        if (left || right) warnIfCreativeOrSpectator(src, player);
        return 1;
    }

    private static int soundTest(CommandSourceStack src)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        float yawRad = (float) Math.toRadians(player.getYRot());
        // Left vector in horizontal plane (MC yaw=0 -> +Z forward, +X is left).
        double lx = Math.cos(yawRad) * 5.0;
        double lz = Math.sin(yawRad) * 5.0;
        player.level().playSound(null, player.getX() + lx, player.getY() + 1.0, player.getZ() + lz,
                SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.0F, 1.0F);
        src.sendSuccess(() -> Component.literal("Played test bell 5 blocks to your LEFT"), false);
        return 1;
    }

    private static int setDigestion(CommandSourceStack src, boolean missing)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        SpikeState.setAndSync(player, SpikeState.get(player).withDigestionMissing(missing));
        src.sendSuccess(() -> Component.literal("Digestion missing=" + missing), false);
        if (missing) warnIfCreativeOrSpectator(src, player);
        return 1;
    }

    private static int clearForeignArm(CommandSourceStack src)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        SpikeState.setAndSync(player, SpikeState.get(player).withForeignArm(Optional.empty(), Optional.empty(), false, false));
        src.sendSuccess(() -> Component.literal("Cleared foreign arm"), false);
        return 1;
    }

    private static int setForeignArm(CommandSourceStack src, String uuidText, String name, boolean slim, boolean right)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        UUID uuid = UUID.fromString(uuidText);
        SpikeState.setAndSync(player, SpikeState.get(player).withForeignArm(Optional.of(uuid), Optional.of(name), slim, right));
        src.sendSuccess(() -> Component.literal("Set foreign " + (right ? "right" : "left")
                + " arm: " + name + " (" + uuid + ", slim=" + slim + ")"), false);
        return 1;
    }

    private static int spawnCorpse(CommandSourceStack src)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        CorpseSpikeEntity corpse = Spike5Corpse.spawnFor(player, 72000L);
        src.sendSuccess(() -> Component.literal("Spawned spike corpse id=" + corpse.getId()), false);
        return 1;
    }

    private static int clearCorpses(CommandSourceStack src) {
        var corpses = src.getLevel().getEntities(Spike5Corpse.CORPSE_TYPE.get(), e -> true);
        int count = corpses.size();
        corpses.forEach(net.minecraft.world.entity.Entity::discard);
        src.sendSuccess(() -> Component.literal("Discarded " + count + " spike corpse(s)"), false);
        return count;
    }

    private static int setScale(CommandSourceStack src, double scale)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        var attr = player.getAttribute(Attributes.SCALE);
        if (attr != null) {
            attr.removeModifier(SCALE_MODIFIER_ID);
            if (Math.abs(scale - 1.0) > 1e-4) {
                attr.addTransientModifier(new AttributeModifier(
                        SCALE_MODIFIER_ID, scale - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
        player.refreshDimensions();
        src.sendSuccess(() -> Component.literal("Scale set to " + scale), false);
        return 1;
    }
}
