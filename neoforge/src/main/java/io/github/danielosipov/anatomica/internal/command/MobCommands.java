package io.github.danielosipov.anatomica.internal.command;

import com.google.gson.GsonBuilder;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.loadout.MobLoadoutDefinition;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.mob.MobBodyServiceImpl;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/** {@code mob assign|clear} and {@code data dump mob_loadout} (Spec 19.1). */
public final class MobCommands {
    private static final DynamicCommandExceptionType UNKNOWN_LOADOUT = new DynamicCommandExceptionType(
            id -> Component.translatableWithFallback("commands.anatomica.mob.unknown_loadout", "Unknown mob loadout %s", id));
    private static final SuggestionProvider<CommandSourceStack> LOADOUTS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(loadouts().keySet().stream().map(AnatomicaId::toString), builder);

    private MobCommands() {}

    public static void attach(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("mob")
                .then(Commands.literal("assign").then(Commands.argument("targets", EntityArgument.entities())
                        .then(Commands.argument("loadout", ResourceLocationArgument.id()).suggests(LOADOUTS)
                                .executes(MobCommands::assign))))
                .then(Commands.literal("clear").then(Commands.argument("targets", EntityArgument.entities())
                        .executes(MobCommands::clear))));
        root.then(Commands.literal("data").then(Commands.literal("dump").then(Commands.literal("mob_loadout")
                .executes(MobCommands::dumpAll)
                .then(Commands.argument("id", ResourceLocationArgument.id()).suggests(LOADOUTS)
                        .executes(MobCommands::dumpOne)))));
    }

    private static int assign(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ResourceLocation id = IdConvert.toMc(loadout(ctx, "loadout").id());
        int assigned = 0;
        for (Entity target : EntityArgument.getEntities(ctx, "targets")) {
            if (MobBodyServiceImpl.INSTANCE.supports(target) && MobBodyServiceImpl.INSTANCE.assignFrom((Mob) target, id)) {
                assigned++;
            }
        }
        return report(ctx, assigned, "commands.anatomica.mob.assigned", "Gave a body to %s mobs");
    }

    private static int clear(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        int cleared = 0;
        for (Entity target : EntityArgument.getEntities(ctx, "targets")) {
            if (target instanceof Mob mob && MobBodyServiceImpl.INSTANCE.clear(mob)) {
                cleared++;
            }
        }
        return report(ctx, cleared, "commands.anatomica.mob.cleared", "Removed the bodies of %s mobs");
    }

    private static int report(CommandContext<CommandSourceStack> ctx, int count, String key, String fallback) {
        if (count == 0) {
            ctx.getSource().sendFailure(Component.translatableWithFallback("commands.anatomica.mob.none",
                    "No mob was changed"));
        } else {
            ctx.getSource().sendSuccess(() -> Component.translatableWithFallback(key, fallback, Integer.toString(count)), true);
        }
        return count;
    }

    private static int dumpAll(CommandContext<CommandSourceStack> ctx) {
        String ids = loadouts().keySet().stream().map(AnatomicaId::toString).sorted().collect(Collectors.joining(", "));
        ctx.getSource().sendSuccess(() -> Component.literal("Mob loadouts: " + (ids.isEmpty() ? "<none>" : ids)), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int dumpOne(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        MobLoadoutDefinition def = loadout(ctx, "id");
        String json = new GsonBuilder().setPrettyPrinting().create().toJson(def.rawJson());
        ctx.getSource().sendSuccess(() -> Component.literal(def.id() + " = " + json), false);
        return Command.SINGLE_SUCCESS;
    }

    private static MobLoadoutDefinition loadout(CommandContext<CommandSourceStack> ctx, String argument)
            throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(ctx, argument);
        MobLoadoutDefinition def = loadouts().get(IdConvert.toCore(id));
        if (def == null) {
            throw UNKNOWN_LOADOUT.create(id.toString());
        }
        return def;
    }

    private static Map<AnatomicaId, MobLoadoutDefinition> loadouts() {
        return AnatomicaRuntime.body().serverDataPack().mobLoadouts();
    }
}
