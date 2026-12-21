package io.github.danielosipov.anatomica.internal.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.CommandNode;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.PartState;
import io.github.danielosipov.anatomica.api.body.PartView;
import io.github.danielosipov.anatomica.api.procedure.ProcedureRejectedException;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.api.runtime.ResourceView;
import io.github.danielosipov.anatomica.core.death.OnDeath;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.deficit.DeficitDefinition;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.body.BodyHolders;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.procedure.InstantPartState;
import io.github.danielosipov.anatomica.internal.procedure.InstantReset;
import io.github.danielosipov.anatomica.internal.procedure.ProcedureServiceImpl;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Registers {@code /anatomica inspect [target]}, {@code /anatomica set <part> natural|missing [target]},
 * and the procedure commands from {@link ProcedureCommands}.
 */
public final class AnatomicaCommands {
    private static final DynamicCommandExceptionType UNKNOWN_PART = new DynamicCommandExceptionType(
            id -> Component.translatableWithFallback("commands.anatomica.set.unknown_part", "Unknown body part: %s", id));
    private static final DynamicCommandExceptionType NO_BODY = new DynamicCommandExceptionType(
            name -> Component.translatableWithFallback("commands.anatomica.no_body", "%s has no Anatomica body", name));
    private static final DynamicCommandExceptionType NON_REMOVABLE = new DynamicCommandExceptionType(
            id -> Component.translatableWithFallback("commands.anatomica.set.non_removable", "Body part %s is not removable", id));
    private static final DynamicCommandExceptionType INVALID_STATE = new DynamicCommandExceptionType(
            state -> Component.literal("Invalid state '" + state + "' (expected natural or missing)"));

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_PARTS = (ctx, builder) -> {
        List<ResourceLocation> ids = AnatomicaRuntime.body().serverDataPack().schema().parts().keySet().stream()
                .map(IdConvert::toMc)
                .toList();
        return SharedSuggestionProvider.suggestResource(ids, builder);
    };

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_STATES =
            (ctx, builder) -> SharedSuggestionProvider.suggest(List.of("natural", "missing"), builder);

    static final String RESET_MARKERS_FLAG = "--markers";

    private AnatomicaCommands() {}

    public static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> admin = Commands.literal(AnatomicaMod.MOD_ID)
                .then(Commands.literal("inspect")
                        .executes(ctx -> inspect(ctx.getSource(), ctx.getSource().getPlayerOrException()))
                        .then(Commands.argument("target", EntityArgument.entity())
                                .executes(ctx -> inspect(ctx.getSource(), bodyHolder(ctx)))))
                .then(Commands.literal("set")
                        .then(Commands.argument("part", ResourceLocationArgument.id())
                                .suggests(SUGGEST_PARTS)
                                .then(Commands.argument("state", StringArgumentType.word())
                                        .suggests(SUGGEST_STATES)
                                        .executes(ctx -> setPart(ctx, ctx.getSource().getPlayerOrException()))
                                        .then(Commands.argument("target", EntityArgument.player())
                                                .executes(ctx -> setPart(ctx, EntityArgument.getPlayer(ctx, "target")))))))
                .then(Commands.literal("reset")
                        .executes(ctx -> reset(ctx.getSource(), ctx.getSource().getPlayerOrException(), false))
                        .then(Commands.literal(RESET_MARKERS_FLAG)
                                .executes(ctx -> reset(ctx.getSource(), ctx.getSource().getPlayerOrException(), true)))
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> reset(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"), false))
                                .then(Commands.literal(RESET_MARKERS_FLAG)
                                        .executes(ctx -> reset(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"),
                                                true)))));
        ProcedureCommands.attach(admin);
        RuntimeCommands.attach(admin);
        DeathCommands.attach(admin);
        MobCommands.attach(admin);
        // Operator subcommands keep permission 2; only "die" is open to every player (Spec 19.1).
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(AnatomicaMod.MOD_ID);
        for (CommandNode<CommandSourceStack> child : admin.build().getChildren()) {
            // createBuilder copies command and redirect, not the child nodes.
            var restricted = child.createBuilder().requires(src -> src.hasPermission(2));
            child.getChildren().forEach(restricted::then);
            root.then(restricted);
        }
        root.then(DeathCommands.die());
        event.getDispatcher().register(root);
    }

    private static int setPart(CommandContext<CommandSourceStack> ctx, ServerPlayer target) throws CommandSyntaxException {
        ResourceLocation rawPart = ResourceLocationArgument.getId(ctx, "part");
        String rawState = StringArgumentType.getString(ctx, "state").toLowerCase(Locale.ROOT);
        PartState targetState = switch (rawState) {
            case "natural" -> PartState.NATURAL;
            case "missing" -> PartState.MISSING;
            default -> throw INVALID_STATE.create(rawState);
        };

        BodySchema schema = AnatomicaRuntime.body().serverDataPack().schema();
        ResourceLocation resolvedId = resolvePartId(schema, rawPart);
        AnatomicaId coreId = IdConvert.toCore(resolvedId);
        PartDefinition def = schema.part(coreId).orElse(null);
        if (def == null) {
            throw UNKNOWN_PART.create(rawPart.toString());
        }
        if (targetState == PartState.MISSING && !def.removable()) {
            throw NON_REMOVABLE.create(resolvedId.toString());
        }

        ValidationResult result;
        try {
            result = InstantPartState.set(target, resolvedId, targetState);
        } catch (ProcedureRejectedException ex) {
            ctx.getSource().sendFailure(Component.literal(ex.getMessage()));
            return 0;
        }
        if (!result.isValid()) {
            ProcedureCommands.report(ctx.getSource(), result);
            return 0;
        }
        String stateName = targetState.name().toLowerCase(Locale.ROOT);
        ctx.getSource().sendSuccess(
                () -> Component.translatableWithFallback(
                        "commands.anatomica.set.success",
                        "Set %s on %s to %s",
                        resolvedId.toString(),
                        target.getName().getString(),
                        stateName
                ),
                true
        );
        return Command.SINGLE_SUCCESS;
    }

    /** {@code /anatomica reset}: a natural self-origin body, implants destroyed (Spec 19.1). */
    private static int reset(CommandSourceStack source, ServerPlayer target, boolean markers) {
        ValidationResult result;
        try {
            result = InstantReset.reset(target, markers);
        } catch (ProcedureRejectedException ex) {
            source.sendFailure(Component.literal(ex.getMessage()));
            return 0;
        }
        if (!result.isValid()) {
            ProcedureCommands.report(source, result);
            return 0;
        }
        source.sendSuccess(() -> Component.translatableWithFallback(
                markers ? "commands.anatomica.reset.success_markers" : "commands.anatomica.reset.success",
                markers ? "Reset the body of %s, markers included" : "Reset the body of %s",
                target.getName().getString()), true);
        return Command.SINGLE_SUCCESS;
    }

    private static ResourceLocation resolvePartId(BodySchema schema, ResourceLocation rawPart) {
        if (schema.part(IdConvert.toCore(rawPart)).isPresent()) {
            return rawPart;
        }
        if ("minecraft".equals(rawPart.getNamespace())) {
            AnatomicaId fallback = AnatomicaId.of(AnatomicaMod.MOD_ID, rawPart.getPath());
            if (schema.part(fallback).isPresent()) {
                return IdConvert.toMc(fallback);
            }
        }
        return rawPart;
    }

    private static LivingEntity bodyHolder(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        Entity target = EntityArgument.getEntity(ctx, "target");
        if (target instanceof LivingEntity living && BodyHolders.isActive(living)) {
            return living;
        }
        throw NO_BODY.create(target.getName().getString());
    }

    private static int inspect(CommandSourceStack source, LivingEntity target) {
        BodyView view = AnatomicaApi.body(target).orElseThrow();
        BodyState raw = BodyHolders.state(target);

        sendLine(source, "commands.anatomica.inspect.header", "=== Anatomica Body: %s ===", target.getName().getString());
        sendLine(source, "commands.anatomica.inspect.unmodified", "Unmodified: %s", Boolean.toString(view.isUnmodified()));

        String partsSummary = view.parts().values().stream()
                .map(AnatomicaCommands::formatPart)
                .collect(Collectors.joining(", "));
        source.sendSuccess(() -> Component.translatableWithFallback(
                "commands.anatomica.inspect.parts",
                "Parts (%s):",
                Integer.toString(view.parts().size())
        ).copy().append(" ").append(partsSummary), false);

        sendLine(source, "commands.anatomica.inspect.functions", "Active Functions (%s): %s",
                Integer.toString(view.functions().size()),
                joinOrNone(view.functions().stream().map(ResourceLocation::toString).sorted()));
        AnatomicaDataPack pack = AnatomicaRuntime.body().serverDataPack();
        sendLine(source, "commands.anatomica.inspect.deficits", "Active Deficits: %s",
                joinOrNone(view.activeDeficits().stream().sorted().map(id -> id + formatReplaces(pack, id))));
        sendLine(source, "commands.anatomica.inspect.markers", "Body Markers: %s",
                joinOrNone(raw.markers().entrySet().stream()
                        .map(e -> e.getKey() + (e.getValue().isEmpty() ? "" : "=" + e.getValue()))));
        sendLine(source, "commands.anatomica.inspect.implants", "Installed Implants (%s): %s",
                Integer.toString(raw.implants().size()),
                joinOrNone(raw.implants().values().stream()
                        .map(i -> i.implantId() + formatVariant(i.variant()) + "@" + i.slotAddress() + "[" + i.instanceId() + "]"
                                + (i.inactive() ? "(inactive=" + formatReasons(i.inactiveReasons()) + ")" : "")
                                + formatOnDeath(pack, i))));
        sendLine(source, "commands.anatomica.inspect.visible", "Visible Implants (%s): %s",
                Integer.toString(view.visibleImplants().size()),
                joinOrNone(view.visibleImplants().stream()
                        .map(v -> v.implantId() + formatVariant(v.variant()) + "@" + v.hostPartId()
                                + v.slotId().map(s -> "#" + s).orElse("")
                                + (v.inactive() ? "(inactive)" : ""))));
        sendLine(source, "commands.anatomica.inspect.slots", "Slots (%s): %s",
                Integer.toString(view.slots().size()),
                joinOrNone(view.slots().values().stream()
                        .map(s -> s.address() + s.category().map(c -> "<" + c + ">").orElse("")
                                + s.occupant().map(o -> "=" + o).orElse("=free"))));
        sendLine(source, "commands.anatomica.inspect.resources", "Resources: %s",
                joinOrNone(view.resources().values().stream().map(AnatomicaCommands::formatResource)));
        sendLine(source, "commands.anatomica.inspect.runtime", "Implant Runtime: %s",
                joinOrNone(view.implants().stream().map(i -> formatRuntime(view, i)).filter(s -> !s.isEmpty())));
        sendLine(source, "commands.anatomica.inspect.hotkeys", "Hotkeys: %s",
                joinOrNone(raw.implants().values().stream().flatMap(i -> i.hotkeys().entrySet().stream()
                        .map(e -> e.getValue() + "=" + e.getKey() + "[" + i.instanceId() + "]"))));
        sendLine(source, "commands.anatomica.inspect.timestamps", "Last Procedure (world_time=%s, play_time=%s)",
                Long.toString(raw.lastProcedureWorldTime()),
                Long.toString(raw.lastProcedurePlayTime()));
        sendLine(source, "commands.anatomica.inspect.grace_timers", "Vital Grace Timers: %s",
                joinOrNone(raw.graceTimers().entrySet().stream()
                        .map(e -> e.getKey() + "=" + e.getValue() + "t ("
                                + e.getValue() / SharedConstants.TICKS_PER_SECOND + "s)")));
        sendLine(source, "commands.anatomica.inspect.running", "Running Procedures: %s",
                joinOrNone(ProcedureServiceImpl.INSTANCE.runningFor(target.getUUID()).stream()
                        .map(r -> r.id() + (r.procedure().patient() == target ? "(patient)" : "(surgeon)"))));

        List<String> modNames = new ArrayList<>();
        BuiltInRegistries.ATTRIBUTE.holders().forEach(attr -> collectAnatomicaModifiers(target, attr,
                attr.key().location().getPath(), modNames));
        sendLine(source, "commands.anatomica.inspect.modifiers", "Active Anatomica Modifiers: %s",
                joinOrNone(modNames.stream()));

        return Command.SINGLE_SUCCESS;
    }

    /** {@code (replaces a, b)} for a rule that suppresses others; empty otherwise. */
    private static String formatReplaces(AnatomicaDataPack pack, ResourceLocation ruleId) {
        DeficitDefinition rule = pack.deficits().get(IdConvert.toCore(ruleId));
        if (rule == null || rule.replaces().isEmpty()) {
            return "";
        }
        return rule.replaces().stream().map(Object::toString).sorted()
                .collect(Collectors.joining(", ", "(replaces ", ")"));
    }

    /**
     * {@code {on_death keep/corpse@0.5}}: the routing with and without keepInventory, with its chance below 1. A
     * different one for mobs follows: {@code {on_death keep/corpse, mob drop@0.1}}.
     */
    private static String formatOnDeath(AnatomicaDataPack pack, ImplantInstanceRecord inst) {
        return pack.implant(inst).map(ImplantDefinition::onDeath).map(onDeath ->
                "{on_death " + formatRoute(onDeath.keepInventory()) + "/" + formatRoute(onDeath.noKeepInventory())
                        + (onDeath.mob().equals(onDeath.noKeepInventory()) ? "" : ", mob " + formatRoute(onDeath.mob()))
                        + "}").orElse("{unknown: kept}");
    }

    private static String formatVariant(Optional<String> variant) {
        return variant.map(v -> "~" + v).orElse("");
    }

    private static String formatRoute(OnDeath.Entry entry) {
        return entry.route().wireName() + (entry.chance() < 1.0 ? "@" + entry.chance() : "");
    }

    private static void sendLine(CommandSourceStack source, String key, String fallback, Object... args) {
        source.sendSuccess(() -> Component.translatableWithFallback(key, fallback, args), false);
    }

    private static String joinOrNone(Stream<String> values) {
        String joined = values.collect(Collectors.joining(", "));
        return joined.isEmpty() ? "<none>" : joined;
    }

    private static String formatPart(PartView part) {
        StringBuilder sb = new StringBuilder();
        sb.append(part.partId()).append('=').append(part.state().name().toLowerCase(Locale.ROOT));
        if (part.origin().isPresent() && !(part.origin().get() instanceof PartOrigin.Self)) {
            sb.append('[').append(part.origin().get()).append(']');
        }
        if (part.replacementId().isPresent()) {
            sb.append("(repl=").append(part.replacementId().get()).append(')');
        }
        if (!part.markers().isEmpty()) {
            sb.append("{markers=").append(part.markers()).append('}');
        }
        return sb.toString();
    }

    private static String formatResource(ResourceView resource) {
        return switch (resource) {
            case ResourceView.Allocation a -> a.id() + "=" + a.used() + "/" + a.max() + a.tier().map(t -> "{" + t + "}").orElse("");
            case ResourceView.Pool p -> p.id() + "=" + String.format(Locale.ROOT, "%.2f", p.current()) + "/" + p.max()
                    + "(" + String.format(Locale.ROOT, "%+.3f", p.netRatePerTick()) + "/t)";
        };
    }

    /** Each inactive reason with its end ({@code open} without one), sorted by reason. */
    private static String formatReasons(Map<AnatomicaId, Long> reasons) {
        return reasons.entrySet().stream().sorted(Map.Entry.comparingByKey(Comparator.comparing(AnatomicaId::toString)))
                .map(e -> e.getKey() + "@" + (e.getValue() > 0 ? e.getValue().toString() : "open"))
                .collect(Collectors.joining(","));
    }

    /** Inactive reasons, maturation counters, ability cooldowns and toggles of one instance; empty if it has none. */
    private static String formatRuntime(BodyView view, ImplantInstance inst) {
        List<String> parts = new ArrayList<>();
        if (inst.inactive()) {
            parts.add("inactive=" + inst.inactiveReasons().stream().map(ResourceLocation::toString).sorted()
                    .collect(Collectors.joining(",")));
        }
        view.maturation(inst.instanceId()).values().forEach(m -> parts.add(m.counter() + "=" + m.elapsedTicks() + "/"
                + m.durationTicks() + "(stage " + m.stage() + "/" + m.stageCount() + "," + m.clock().name().toLowerCase(Locale.ROOT) + ")"));
        view.abilities(inst.instanceId()).forEach(a -> parts.add(a.abilityId() + "[" + a.input().name().toLowerCase(Locale.ROOT)
                + a.toggleOn().map(on -> on ? ",on" : ",off").orElse("")
                + (a.cooldownRemainingTicks() > 0 ? ",cd=" + a.cooldownRemainingTicks() : "") + "]"));
        return parts.isEmpty() ? "" : inst.implantId() + "[" + inst.instanceId() + "]{" + String.join(", ", parts) + "}";
    }

    private static void collectAnatomicaModifiers(
            LivingEntity holder,
            Holder<Attribute> attr,
            String label,
            List<String> out
    ) {
        var inst = holder.getAttribute(attr);
        if (inst == null) {
            return;
        }
        for (AttributeModifier mod : inst.getModifiers()) {
            if (AnatomicaMod.MOD_ID.equals(mod.id().getNamespace())) {
                out.add(label + ":" + mod.id() + "=" + mod.amount());
            }
        }
    }
}
