package io.github.danielosipov.anatomica.internal.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.runtime.ActivationResult;
import io.github.danielosipov.anatomica.api.runtime.BindResult;
import io.github.danielosipov.anatomica.api.runtime.RuntimeService;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.hud.ResourceHud;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * Runtime commands (Spec 19.1): {@code disable}, {@code enable}, {@code maturation}, {@code resource},
 * {@code ability} (debug) and the runtime {@code data dump} sections. Each routes through {@link RuntimeService}, so
 * events fire exactly as for mod calls.
 */
final class RuntimeCommands {
    private static final DynamicCommandExceptionType REJECTED = new DynamicCommandExceptionType(
            msg -> Component.translatableWithFallback("commands.anatomica.runtime.rejected", "Rejected: %s", msg));
    private static final DynamicCommandExceptionType NEEDS_COUNTER = new DynamicCommandExceptionType(
            counters -> Component.translatableWithFallback("commands.anatomica.maturation.needs_counter",
                    "Name the counter: %s", counters));

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_RESOURCES = (ctx, builder) ->
            SharedSuggestionProvider.suggestResource(pack().resources().keySet().stream().map(IdConvert::toMc), builder);

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_ABILITIES = (ctx, builder) ->
            SharedSuggestionProvider.suggestResource(pack().implants().values().stream()
                    .flatMap(def -> def.abilityAndZoomIds().stream()).map(IdConvert::toMc), builder);

    private RuntimeCommands() {}

    static void attach(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("disable").then(ref().then(Commands.argument("ticks", IntegerArgumentType.integer(1))
                .executes(ctx -> disable(ctx, self(ctx)))
                .then(target(ctx -> disable(ctx, EntityArgument.getPlayer(ctx, "target")))))));
        root.then(Commands.literal("enable").then(ref()
                .executes(ctx -> enable(ctx, self(ctx)))
                .then(target(ctx -> enable(ctx, EntityArgument.getPlayer(ctx, "target"))))));
        root.then(Commands.literal("maturation").then(ref().then(Commands.literal("set")
                .then(Commands.argument("value", LongArgumentType.longArg(0))
                        .executes(ctx -> maturation(ctx, self(ctx), null))
                        .then(Commands.argument("counter", StringArgumentType.word())
                                .executes(ctx -> maturation(ctx, self(ctx), StringArgumentType.getString(ctx, "counter")))
                                .then(target(ctx -> maturation(ctx, EntityArgument.getPlayer(ctx, "target"),
                                        StringArgumentType.getString(ctx, "counter")))))))));
        root.then(Commands.literal("resource").then(Commands.argument("resource", ResourceLocationArgument.id())
                .suggests(SUGGEST_RESOURCES)
                .then(Commands.literal("set").then(Commands.argument("value", DoubleArgumentType.doubleArg())
                        .executes(ctx -> setResource(ctx, self(ctx)))
                        .then(target(ctx -> setResource(ctx, EntityArgument.getPlayer(ctx, "target"))))))));
        root.then(Commands.literal("ability")
                .then(Commands.literal("activate").then(ref().then(ability()
                        .executes(ctx -> activate(ctx, self(ctx)))
                        .then(target(ctx -> activate(ctx, EntityArgument.getPlayer(ctx, "target")))))))
                .then(Commands.literal("bind").then(key().then(ref().then(ability()
                        .executes(ctx -> bind(ctx, self(ctx)))
                        .then(target(ctx -> bind(ctx, EntityArgument.getPlayer(ctx, "target"))))))))
                .then(Commands.literal("unbind").then(ref().then(ability()
                        .executes(ctx -> unbind(ctx, self(ctx)))
                        .then(target(ctx -> unbind(ctx, EntityArgument.getPlayer(ctx, "target"))))))));
        root.then(Commands.literal("data").then(Commands.literal("dump")
                .then(Commands.literal("resource").executes(RuntimeCommands::dumpResources))
                .then(Commands.literal("runtime").executes(ctx -> dumpModel(ctx, "Runtime",
                        pack().model(ModelSections.RUNTIME))))
                .then(Commands.literal("abilities").executes(ctx -> dumpModel(ctx, "Abilities",
                        pack().model(ModelSections.ABILITIES))))
                .then(Commands.literal("power").executes(ctx -> dumpModel(ctx, "Power",
                        pack().model(ModelSections.POWER))))
                .then(Commands.literal("view").executes(ctx -> dumpModel(ctx, "View",
                        pack().model(ModelSections.VIEW))))
                .then(Commands.literal("hud").executes(ctx -> dumpModel(ctx, "HUD",
                        pack().model(ModelSections.HUD))))));
    }

    private static int disable(CommandContext<CommandSourceStack> ctx, ServerPlayer target) throws CommandSyntaxException {
        ImplantInstance inst = instance(ctx, target);
        int ticks = IntegerArgumentType.getInteger(ctx, "ticks");
        boolean done = guarded(() -> runtime().disable(target, inst.instanceId(), ticks));
        reply(ctx, done ? "commands.anatomica.disable.success" : "commands.anatomica.disable.cancelled",
                done ? "Disabled %s for %s ticks" : "Disable of %s was cancelled by a listener",
                label(inst), Integer.toString(ticks));
        return done ? Command.SINGLE_SUCCESS : 0;
    }

    private static int enable(CommandContext<CommandSourceStack> ctx, ServerPlayer target) throws CommandSyntaxException {
        ImplantInstance inst = instance(ctx, target);
        boolean done = runtime().enable(target, inst.instanceId());
        reply(ctx, done ? "commands.anatomica.enable.success" : "commands.anatomica.enable.not_disabled",
                done ? "Enabled %s" : "%s is not disabled", label(inst));
        return done ? Command.SINGLE_SUCCESS : 0;
    }

    private static int maturation(CommandContext<CommandSourceStack> ctx, ServerPlayer target, String counter)
            throws CommandSyntaxException {
        ImplantInstance inst = instance(ctx, target);
        long value = LongArgumentType.getLong(ctx, "value");
        String resolved = counter;
        if (resolved == null) {
            Set<String> counters = pack().implant(IdConvert.toCore(inst.implantId()))
                    .map(ImplantDefinition::maturation).map(m -> m.keySet()).orElse(Set.of());
            if (counters.size() != 1) {
                throw NEEDS_COUNTER.create(counters.isEmpty() ? "<none>" : String.join(", ", counters));
            }
            resolved = counters.iterator().next();
        }
        String finalCounter = resolved;
        guarded(() -> {
            runtime().setMaturation(target, inst.instanceId(), finalCounter, value);
            return true;
        });
        var view = AnatomicaApi.body(target).orElseThrow().maturation(inst.instanceId()).get(finalCounter);
        reply(ctx, "commands.anatomica.maturation.success", "Maturation %s/%s = %s ticks (stage %s/%s)",
                label(inst), finalCounter, Long.toString(view.elapsedTicks()), Integer.toString(view.stage()),
                Integer.toString(view.stageCount()));
        return Command.SINGLE_SUCCESS;
    }

    private static int setResource(CommandContext<CommandSourceStack> ctx, ServerPlayer target)
            throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(ctx, "resource");
        double value = DoubleArgumentType.getDouble(ctx, "value");
        double stored = guarded(() -> runtime().setResource(target, id, value));
        reply(ctx, "commands.anatomica.resource.success", "%s = %s", id.toString(), Double.toString(stored));
        return Command.SINGLE_SUCCESS;
    }

    private static int activate(CommandContext<CommandSourceStack> ctx, ServerPlayer target)
            throws CommandSyntaxException {
        ImplantInstance inst = instance(ctx, target);
        ResourceLocation ability = ResourceLocationArgument.getId(ctx, "ability");
        var result = runtime().activateAbility(target, inst.instanceId(), ability);
        reply(ctx, "commands.anatomica.ability.activate", "Ability %s of %s -> %s", ability.toString(), label(inst),
                result.name());
        return result == ActivationResult.SUCCESS ? Command.SINGLE_SUCCESS : 0;
    }

    private static int bind(CommandContext<CommandSourceStack> ctx, ServerPlayer target) throws CommandSyntaxException {
        Hotkey hotkey = guarded(() -> Hotkey.parse(StringArgumentType.getString(ctx, "key")));
        return setHotkey(ctx, target, Optional.of(hotkey), "commands.anatomica.ability.bind",
                "Hotkey %s for %s of %s -> %s");
    }

    private static int unbind(CommandContext<CommandSourceStack> ctx, ServerPlayer target)
            throws CommandSyntaxException {
        return setHotkey(ctx, target, Optional.empty(), "commands.anatomica.ability.unbind",
                "Cleared hotkey (%s) of %s of %s -> %s");
    }

    private static int setHotkey(CommandContext<CommandSourceStack> ctx, ServerPlayer target, Optional<Hotkey> hotkey,
            String key, String fallback) throws CommandSyntaxException {
        ImplantInstance inst = instance(ctx, target);
        ResourceLocation ability = ResourceLocationArgument.getId(ctx, "ability");
        String shown = hotkey.map(Hotkey::toString).orElseGet(() ->
                Optional.ofNullable(AnatomicaApi.body(target).orElseThrow().hotkeys(inst.instanceId()).get(ability))
                        .map(old -> IdConvert.toCore(old).toString()).orElse("none"));
        BindResult result = runtime().setHotkey(target, inst.instanceId(), ability, hotkey.map(IdConvert::toApi));
        reply(ctx, key, fallback, shown, ability.toString(), label(inst), result.name());
        return result == BindResult.OK ? Command.SINGLE_SUCCESS : 0;
    }

    private static int dumpResources(CommandContext<CommandSourceStack> ctx) {
        String resources = pack().resources().values().stream().map(RuntimeCommands::describe)
                .collect(Collectors.joining(", "));
        ctx.getSource().sendSuccess(() -> Component.literal("Resources: " + (resources.isEmpty() ? "<none>" : resources)),
                false);
        return Command.SINGLE_SUCCESS;
    }

    private static String describe(ResourceDefinition def) {
        return switch (def) {
            case ResourceDefinition.Allocation a -> a.id() + "[allocation,base_max=" + a.baseMax() + ",tiers="
                    + a.tiers().stream().map(t -> t.id() + ">" + t.above()).toList() + maxAttribute(a) + hud(a) + "]";
            case ResourceDefinition.Pool p -> p.id() + "[pool,base_max=" + p.baseMax() + ",regen=" + p.baseRegenPerTick()
                    + ",initial=" + (p.initial().isPresent() ? Double.toString(p.initial().getAsDouble()) : "max")
                    + maxAttribute(p) + hud(p) + "]";
        };
    }

    private static String maxAttribute(ResourceDefinition def) {
        return def.maxAttribute().map(id -> ",max_attribute=" + id).orElse("");
    }

    private static String hud(ResourceDefinition def) {
        return def.hud() == ResourceHud.AUTO ? "" : ",hud=" + def.hud().wireName();
    }

    /** Prints a model config for {@code data dump}. */
    static int dumpModel(CommandContext<CommandSourceStack> ctx, String label, Object model) {
        ctx.getSource().sendSuccess(() -> Component.literal(label + ": " + model), false);
        return Command.SINGLE_SUCCESS;
    }

    // ---- helpers ----

    /** Turns the service's documented argument rejections into command failures. */
    private static <T> T guarded(Supplier<T> call) throws CommandSyntaxException {
        try {
            return call.get();
        } catch (IllegalArgumentException ex) {
            throw REJECTED.create(ex.getMessage());
        }
    }

    private static ArgumentBuilder<CommandSourceStack, ?> ref() {
        return Commands.argument("ref", StringArgumentType.string()).suggests(InstanceRefResolver.SUGGEST_INSTANCES);
    }

    private static ArgumentBuilder<CommandSourceStack, ?> ability() {
        return Commands.argument("ability", ResourceLocationArgument.id()).suggests(SUGGEST_ABILITIES);
    }

    private static ArgumentBuilder<CommandSourceStack, ?> key() {
        return Commands.argument("key", StringArgumentType.word());
    }

    private static ArgumentBuilder<CommandSourceStack, ?> target(Command<CommandSourceStack> command) {
        return Commands.argument("target", EntityArgument.player()).executes(command);
    }

    private static ServerPlayer self(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return ctx.getSource().getPlayerOrException();
    }

    private static ImplantInstance instance(CommandContext<CommandSourceStack> ctx, ServerPlayer target)
            throws CommandSyntaxException {
        BodyView view = AnatomicaApi.body(target).orElseThrow();
        return InstanceRefResolver.instance(view, StringArgumentType.getString(ctx, "ref"));
    }

    private static String label(ImplantInstance inst) {
        return inst.implantId() + "[" + inst.instanceId() + "]";
    }

    private static void reply(CommandContext<CommandSourceStack> ctx, String key, String fallback, Object... args) {
        ctx.getSource().sendSuccess(() -> Component.translatableWithFallback(key, fallback, args), true);
    }

    private static RuntimeService runtime() {
        return AnatomicaApi.runtime();
    }

    private static AnatomicaDataPack pack() {
        return AnatomicaRuntime.body().serverDataPack();
    }
}
