package io.github.danielosipov.anatomica.internal.command;

import com.google.gson.GsonBuilder;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.deficit.DeficitDefinition;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.config.AnatomicaServerConfig;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import io.github.danielosipov.anatomica.internal.death.DeathEvents;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/**
 * {@code die} (every player, Spec 19.1), {@code corpse clear} and {@code data dump deficit|corpse|death}.
 */
public final class DeathCommands {
    private DeathCommands() {}

    /** {@code /anatomica die}: self-termination through a damage type a Totem can stop (Spike 11). */
    public static LiteralArgumentBuilder<CommandSourceStack> die() {
        return Commands.literal("die").executes(DeathCommands::die);
    }

    /** Operator subcommands. */
    public static void attach(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("corpse").then(Commands.literal("clear")
                .executes(ctx -> clear(ctx.getSource(), allCorpses(ctx.getSource())))
                .then(Commands.literal("radius").then(Commands.argument("radius", DoubleArgumentType.doubleArg(0.0))
                        .executes(ctx -> clear(ctx.getSource(),
                                corpsesNear(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "radius"))))))
                .then(Commands.argument("targets", EntityArgument.entities())
                        .executes(ctx -> clear(ctx.getSource(), EntityArgument.getEntities(ctx, "targets"))))));
        root.then(Commands.literal("data").then(Commands.literal("dump")
                .then(Commands.literal("deficit").executes(DeathCommands::dumpDeficits))
                .then(Commands.literal("corpse").executes(DeathCommands::dumpCorpse))
                .then(Commands.literal("death").executes(DeathCommands::dumpDeath))
                .then(Commands.literal("skin").executes(DeathCommands::dumpSkin))));
    }

    private static int die(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (!AnatomicaServerConfig.ALLOW_SELF_TERMINATION.get()) {
            ctx.getSource().sendFailure(Component.translatableWithFallback("commands.anatomica.die.disabled",
                    "Self-termination is disabled on this server"));
            return 0;
        }
        if (!DeathEvents.kill(player, DeathEvents.SELF_TERMINATION)) {
            ctx.getSource().sendFailure(Component.translatableWithFallback("commands.anatomica.die.failed",
                    "You cannot die right now (spawn protection or invulnerability)"));
            return 0;
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int dumpDeath(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Death: " + AnatomicaRuntime.body().serverDataPack().model(ModelSections.DEATH)), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int dumpSkin(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Skin: " + AnatomicaRuntime.body().serverDataPack().model(ModelSections.SKIN)), false);
        return Command.SINGLE_SUCCESS;
    }

    private static List<Entity> allCorpses(CommandSourceStack source) {
        List<Entity> out = new ArrayList<>();
        for (ServerLevel level : source.getServer().getAllLevels()) {
            level.getAllEntities().forEach(e -> {
                if (e instanceof CorpseEntity) {
                    out.add(e);
                }
            });
        }
        return out;
    }

    private static List<Entity> corpsesNear(CommandSourceStack source, double radius) {
        return new ArrayList<>(source.getLevel().getEntitiesOfClass(CorpseEntity.class,
                AABB.ofSize(source.getPosition(), radius * 2.0, radius * 2.0, radius * 2.0),
                c -> c.position().distanceTo(source.getPosition()) <= radius));
    }

    private static int clear(CommandSourceStack source, Collection<? extends Entity> targets) {
        int removed = 0;
        for (Entity e : targets) {
            if (e instanceof CorpseEntity corpse && !corpse.isRemoved()) {
                corpse.discard();
                removed++;
            }
        }
        int count = removed;
        source.sendSuccess(() -> Component.translatableWithFallback("commands.anatomica.corpse.cleared",
                "Removed %s corpses", Integer.toString(count)), true);
        return count;
    }

    private static int dumpDeficits(CommandContext<CommandSourceStack> ctx) {
        Map<AnatomicaId, DeficitDefinition> rules = pack().deficits();
        var gson = new GsonBuilder().setPrettyPrinting().create();
        String body = rules.values().stream()
                .map(r -> r.id() + " = " + gson.toJson(r.rawJson()))
                .collect(Collectors.joining("\n"));
        ctx.getSource().sendSuccess(() -> Component.literal("Deficits (" + rules.size() + "):\n"
                + (body.isEmpty() ? "<none>" : body)), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int dumpCorpse(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.literal("Corpse: " + pack().corpse()), false);
        return Command.SINGLE_SUCCESS;
    }

    private static AnatomicaDataPack pack() {
        return AnatomicaRuntime.body().serverDataPack();
    }
}
