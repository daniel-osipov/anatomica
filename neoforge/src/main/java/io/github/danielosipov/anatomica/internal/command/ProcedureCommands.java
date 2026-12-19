package io.github.danielosipov.anatomica.internal.command;

import io.github.danielosipov.anatomica.core.loadout.FreeSlots;
import static io.github.danielosipov.anatomica.internal.command.InstanceRefResolver.BAD_REF;
import static io.github.danielosipov.anatomica.internal.command.InstanceRefResolver.parseAddress;
import static io.github.danielosipov.anatomica.internal.command.InstanceRefResolver.quote;

import com.google.gson.GsonBuilder;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.ImplantKind;
import io.github.danielosipov.anatomica.api.body.PartView;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.procedure.InstantProcedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureCause;
import io.github.danielosipov.anatomica.api.procedure.ProcedureRejectedException;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.content.ItemServiceImpl;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code install}, {@code remove}, {@code validate}, {@code marker}, and {@code data dump} (Spec 19.1).
 * Every anatomy change goes through the Procedure API with a creative source; warnings count as acknowledged
 * because an operator ran the command.
 */
final class ProcedureCommands {
    private static final DynamicCommandExceptionType UNKNOWN_IMPLANT = new DynamicCommandExceptionType(
            id -> Component.translatableWithFallback("commands.anatomica.unknown_implant", "Unknown implant: %s", id));
    private static final DynamicCommandExceptionType UNKNOWN_VARIANT = new DynamicCommandExceptionType(
            id -> Component.translatableWithFallback("commands.anatomica.unknown_variant", "Unknown variant: %s", id));
    private static final DynamicCommandExceptionType NO_FREE_SLOT = new DynamicCommandExceptionType(
            id -> Component.translatableWithFallback("commands.anatomica.install.no_slot", "No free compatible slot for %s", id));
    private static final DynamicCommandExceptionType NEEDS_TARGET_PART = new DynamicCommandExceptionType(
            id -> Component.translatableWithFallback("commands.anatomica.install.needs_part",
                    "%s replaces several parts; name the part to replace", id));

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_IMPLANTS = (ctx, builder) ->
            SharedSuggestionProvider.suggestResource(pack().knownImplantIds().stream().map(IdConvert::toMc), builder);

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_VARIANTS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(pack().implant(IdConvert.toCore(ResourceLocationArgument.getId(ctx, "implant")))
                    .map(def -> def.variants().keySet()).orElse(Set.of()), builder);

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_SLOTS = (ctx, builder) -> {
        ServerPlayer self = ctx.getSource().getPlayer();
        if (self == null) {
            return builder.buildFuture();
        }
        BodyView view = AnatomicaApi.body(self).orElseThrow();
        List<String> options = view.slots().keySet().stream().map(a -> quote(a.toString())).collect(Collectors.toList());
        view.parts().keySet().forEach(p -> options.add(quote(p.toString())));
        return SharedSuggestionProvider.suggest(options, builder);
    };

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_REFS = (ctx, builder) -> {
        ServerPlayer self = ctx.getSource().getPlayer();
        if (self == null) {
            return builder.buildFuture();
        }
        BodyView view = AnatomicaApi.body(self).orElseThrow();
        List<String> options = view.implants().stream()
                .flatMap(i -> Stream.of(quote(i.instanceId().toString()), quote(i.address().toString()),
                        quote(i.implantId().toString())))
                .collect(Collectors.toList());
        view.parts().values().stream().filter(p -> !p.isMissing()).forEach(p -> options.add(quote(p.partId().toString())));
        return SharedSuggestionProvider.suggest(options, builder);
    };

    private ProcedureCommands() {}

    static void attach(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("install").then(installArgs(false)));
        root.then(Commands.literal("remove").then(removeArgs(false)));
        root.then(Commands.literal("validate")
                .then(Commands.literal("install").then(installArgs(true)))
                .then(Commands.literal("remove").then(removeArgs(true))));
        root.then(Commands.literal("marker")
                .then(markerArgs(true))
                .then(markerArgs(false)));
        root.then(Commands.literal("data").then(Commands.literal("dump")
                .then(Commands.literal("implant").then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests(SUGGEST_IMPLANTS)
                        .executes(ProcedureCommands::dumpImplant)))
                .then(Commands.literal("slot_category").executes(ProcedureCommands::dumpSlotCategories))
                .then(Commands.literal("body").executes(ProcedureCommands::dumpBody))
                .then(Commands.literal("decay").executes(ProcedureCommands::dumpDecay))
                .then(Commands.literal("procedure").executes(ProcedureCommands::dumpProcedure))));
    }

    /** {@code <implant> [variant <variant>] [<slot> [<target>]]}. */
    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> installArgs(boolean dryRun) {
        return Commands.argument("implant", ResourceLocationArgument.id()).suggests(SUGGEST_IMPLANTS)
                .executes(ctx -> install(ctx, false, Optional.empty(), ctx.getSource().getPlayerOrException(), dryRun))
                .then(slotArgs(false, dryRun))
                .then(Commands.literal("variant").then(Commands.argument("variant", StringArgumentType.word())
                        .suggests(SUGGEST_VARIANTS)
                        .executes(ctx -> install(ctx, true, Optional.empty(), ctx.getSource().getPlayerOrException(),
                                dryRun))
                        .then(slotArgs(true, dryRun))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> slotArgs(boolean variant, boolean dryRun) {
        return Commands.argument("slot", StringArgumentType.string()).suggests(SUGGEST_SLOTS)
                .executes(ctx -> install(ctx, variant, Optional.of(StringArgumentType.getString(ctx, "slot")),
                        ctx.getSource().getPlayerOrException(), dryRun))
                .then(Commands.argument("target", EntityArgument.player())
                        .executes(ctx -> install(ctx, variant, Optional.of(StringArgumentType.getString(ctx, "slot")),
                                EntityArgument.getPlayer(ctx, "target"), dryRun)));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> removeArgs(boolean dryRun) {
        return Commands.argument("ref", StringArgumentType.string()).suggests(SUGGEST_REFS)
                .executes(ctx -> remove(ctx, ctx.getSource().getPlayerOrException(), dryRun))
                .then(Commands.argument("target", EntityArgument.player())
                        .executes(ctx -> remove(ctx, EntityArgument.getPlayer(ctx, "target"), dryRun)));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> markerArgs(boolean add) {
        return Commands.literal(add ? "add" : "remove").then(Commands.argument("marker", ResourceLocationArgument.id())
                .executes(ctx -> marker(ctx, add, Optional.empty(), ctx.getSource().getPlayerOrException()))
                .then(Commands.argument("target", EntityArgument.player())
                        .executes(ctx -> marker(ctx, add, Optional.empty(), EntityArgument.getPlayer(ctx, "target"))))
                .then(Commands.literal("part").then(Commands.argument("part", ResourceLocationArgument.id())
                        .executes(ctx -> marker(ctx, add, Optional.of(ResourceLocationArgument.getId(ctx, "part")),
                                ctx.getSource().getPlayerOrException()))
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> marker(ctx, add, Optional.of(ResourceLocationArgument.getId(ctx, "part")),
                                        EntityArgument.getPlayer(ctx, "target")))))));
    }

    private static int install(
            CommandContext<CommandSourceStack> ctx,
            boolean named,
            Optional<String> rawSlot,
            ServerPlayer target,
            boolean dryRun
    ) throws CommandSyntaxException {
        ResourceLocation implantId = ResourceLocationArgument.getId(ctx, "implant");
        ImplantDefinition def = pack().implant(IdConvert.toCore(implantId))
                .orElseThrow(() -> UNKNOWN_IMPLANT.create(implantId.toString()));
        Optional<String> variant = named ? Optional.of(StringArgumentType.getString(ctx, "variant")) : Optional.empty();
        if (!def.hasVariant(variant)) {
            throw UNKNOWN_VARIANT.create(implantId + " (" + variant.orElseThrow() + ")");
        }
        var stack = ItemServiceImpl.INSTANCE.createImplant(implantId, variant);
        BodyView view = AnatomicaApi.body(target).orElseThrow();

        ProcedureStep step;
        if (def.kind() == io.github.danielosipov.anatomica.core.body.ImplantKind.REPLACEMENT) {
            ResourceLocation part;
            if (rawSlot.isPresent()) {
                part = ResourceLocation.tryParse(rawSlot.get());
                if (part == null) {
                    throw BAD_REF.create(rawSlot.get());
                }
            } else if (def.targets().size() == 1) {
                part = IdConvert.toMc(def.targets().iterator().next());
            } else {
                throw NEEDS_TARGET_PART.create(implantId.toString());
            }
            boolean missing = view.part(part).map(PartView::isMissing).orElse(false);
            step = missing ? ProcedureStep.install(stack, part) : ProcedureStep.replace(stack, part);
        } else {
            SlotAddress slot = rawSlot.isPresent() ? parseAddress(rawSlot.get())
                    : FreeSlots.first(AnatomicaRuntime.body().evaluate(target), def)
                    .map(free -> SlotAddress.parse(free.toString()))
                    .orElseThrow(() -> NO_FREE_SLOT.create(implantId.toString()));
            step = ProcedureStep.addExtension(stack, slot);
        }
        return run(ctx.getSource(), target, step, dryRun);
    }

    private static int remove(CommandContext<CommandSourceStack> ctx, ServerPlayer target, boolean dryRun)
            throws CommandSyntaxException {
        String raw = StringArgumentType.getString(ctx, "ref");
        BodyView view = AnatomicaApi.body(target).orElseThrow();
        return run(ctx.getSource(), target, resolveRemoval(view, raw), dryRun);
    }

    /** Resolves an Instance UUID, slot address, part ID, or installed implant ID into a removal step. */
    private static ProcedureStep resolveRemoval(BodyView view, String raw) throws CommandSyntaxException {
        if (InstanceRefResolver.uuid(raw).isEmpty() && !InstanceRefResolver.isAddress(raw)) {
            ResourceLocation id = InstanceRefResolver.parseId(raw);
            if (view.part(id).isPresent()) {
                return ProcedureStep.remove(id);
            }
        }
        return removalOf(InstanceRefResolver.instance(view, raw));
    }

    private static ProcedureStep removalOf(ImplantInstance inst) {
        if (inst.kind() == ImplantKind.REPLACEMENT && inst.address() instanceof SlotAddress.PartTarget target) {
            return ProcedureStep.remove(target.partId());
        }
        return ProcedureStep.removeExtension(inst.instanceId());
    }

    private static int marker(
            CommandContext<CommandSourceStack> ctx,
            boolean add,
            Optional<ResourceLocation> part,
            ServerPlayer target
    ) {
        ResourceLocation marker = ResourceLocationArgument.getId(ctx, "marker");
        ProcedureStep step = add
                ? new ProcedureStep.AddMarker(marker, part, "")
                : new ProcedureStep.RemoveMarker(marker, part);
        return run(ctx.getSource(), target, step, false);
    }

    private static int run(CommandSourceStack source, ServerPlayer target, ProcedureStep step, boolean dryRun) {
        InstantProcedure op = AnatomicaApi.procedures().applyInstant(target, List.of(step),
                AnatomicaApi.procedures().inventorySink(target), ProcedureCause.COMMAND);
        ValidationResult check = op.validation();
        report(source, check);
        if (!check.isValid()) {
            source.sendFailure(Component.translatableWithFallback("commands.anatomica.procedure.blocked",
                    "Procedure blocked (%s errors)", check.errors().size()));
            return 0;
        }
        if (dryRun) {
            source.sendSuccess(() -> Component.translatableWithFallback("commands.anatomica.validate.ok",
                    "Procedure is valid (%s warnings); nothing changed", check.warnings().size()), false);
            return Command.SINGLE_SUCCESS;
        }
        ValidationResult done;
        try {
            done = op.acknowledgeAll().apply();
        } catch (ProcedureRejectedException ex) {
            source.sendFailure(Component.literal(ex.getMessage()));
            return 0;
        }
        if (!done.isValid()) {
            report(source, done);
            return 0;
        }
        source.sendSuccess(() -> Component.translatableWithFallback("commands.anatomica.procedure.done",
                "Procedure completed on %s", target.getName().getString()), true);
        return Command.SINGLE_SUCCESS;
    }

    static void report(CommandSourceStack source, ValidationResult result) {
        for (ValidationMessage m : result.messages()) {
            Component line = Component.literal(m.isError() ? "✖ " : "⚠ ")
                    .append(m.text())
                    .withStyle(m.isError() ? ChatFormatting.RED : ChatFormatting.YELLOW);
            source.sendSystemMessage(line);
        }
    }

    private static int dumpImplant(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(ctx, "id");
        ImplantDefinition def = pack().implant(IdConvert.toCore(id)).orElseThrow(() -> UNKNOWN_IMPLANT.create(id.toString()));
        String json = new GsonBuilder().setPrettyPrinting().serializeNulls().create().toJson(def.rawJson());
        ctx.getSource().sendSuccess(() -> Component.literal(id + " = " + json), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int dumpSlotCategories(CommandContext<CommandSourceStack> ctx) {
        String ids = pack().slotCategories().stream().map(Object::toString).sorted().collect(Collectors.joining(", "));
        ctx.getSource().sendSuccess(() -> Component.literal("Slot categories: " + (ids.isEmpty() ? "<none>" : ids)), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int dumpBody(CommandContext<CommandSourceStack> ctx) {
        String parts = pack().schema().parts().values().stream()
                .map(p -> p.id() + "[" + p.kind().name().toLowerCase(Locale.ROOT)
                        + (p.removable() ? ",removable" : "") + (p.replaceable() ? ",replaceable" : "")
                        + (p.slots().isEmpty() ? "" : ",slots=" + p.slots().keySet()) + "]")
                .collect(Collectors.joining(", "));
        ctx.getSource().sendSuccess(() -> Component.literal("Body: " + parts), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int dumpDecay(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.literal("Decay: " + pack().model(ModelSections.DECAY)), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int dumpProcedure(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.literal("Procedure: " + pack().model(ModelSections.PROCEDURE)), false);
        return Command.SINGLE_SUCCESS;
    }

    private static AnatomicaDataPack pack() {
        return AnatomicaRuntime.body().serverDataPack();
    }

}
