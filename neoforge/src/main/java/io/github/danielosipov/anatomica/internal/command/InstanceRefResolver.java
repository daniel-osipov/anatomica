package io.github.danielosipov.anatomica.internal.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.PartView;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * Resolves the command reference forms of an installed instance: an Instance UUID, a slot address, a part ID (its
 * replacement), or an implant ID installed exactly once.
 */
final class InstanceRefResolver {
    static final DynamicCommandExceptionType BAD_REF = new DynamicCommandExceptionType(
            ref -> Component.translatableWithFallback("commands.anatomica.remove.unknown",
                    "No part, slot, instance, or installed implant matches %s", ref));
    static final DynamicCommandExceptionType AMBIGUOUS = new DynamicCommandExceptionType(
            ids -> Component.translatableWithFallback("commands.anatomica.remove.ambiguous",
                    "Several instances match; use an Instance ID or slot: %s", ids));
    static final DynamicCommandExceptionType BAD_ADDRESS = new DynamicCommandExceptionType(
            raw -> Component.translatableWithFallback("commands.anatomica.bad_address", "Malformed slot address: %s", raw));

    /** Instance UUIDs, slot addresses and implant IDs of the executing player's installed instances. */
    static final SuggestionProvider<CommandSourceStack> SUGGEST_INSTANCES = (ctx, builder) -> {
        ServerPlayer self = ctx.getSource().getPlayer();
        if (self == null) {
            return builder.buildFuture();
        }
        return SharedSuggestionProvider.suggest(installedRefs(AnatomicaApi.body(self).orElseThrow()), builder);
    };

    private InstanceRefResolver() {}

    static ImplantInstance instance(BodyView view, String raw) throws CommandSyntaxException {
        Optional<UUID> uuid = uuid(raw);
        if (uuid.isPresent()) {
            return view.implant(uuid.get()).orElseThrow(() -> BAD_REF.create(raw));
        }
        if (isAddress(raw)) {
            return view.implantAt(parseAddress(raw)).orElseThrow(() -> BAD_REF.create(raw));
        }
        ResourceLocation id = parseId(raw);
        Optional<UUID> replacement = view.part(id).flatMap(PartView::replacementInstanceId);
        if (replacement.isPresent()) {
            return view.implant(replacement.get()).orElseThrow(() -> BAD_REF.create(raw));
        }
        List<ImplantInstance> matches = view.implants().stream().filter(i -> i.implantId().equals(id)).toList();
        if (matches.isEmpty()) {
            throw BAD_REF.create(raw);
        }
        if (matches.size() > 1) {
            throw AMBIGUOUS.create(matches.stream().map(i -> i.instanceId() + "@" + i.address())
                    .collect(Collectors.joining(", ")));
        }
        return matches.getFirst();
    }

    /** Every quoted reference to an installed instance: its UUID, its slot address and its implant ID. */
    static Stream<String> installedRefs(BodyView view) {
        return view.implants().stream().flatMap(i -> Stream.of(quote(i.instanceId().toString()),
                quote(i.address().toString()), quote(i.implantId().toString())));
    }

    static Optional<UUID> uuid(String raw) {
        try {
            return Optional.of(UUID.fromString(raw));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    static boolean isAddress(String raw) {
        return raw.indexOf('#') >= 0;
    }

    static ResourceLocation parseId(String raw) throws CommandSyntaxException {
        try {
            return ResourceLocation.parse(raw);
        } catch (RuntimeException ex) {
            throw BAD_REF.create(raw);
        }
    }

    static SlotAddress parseAddress(String raw) throws CommandSyntaxException {
        try {
            return SlotAddress.parse(raw);
        } catch (RuntimeException ex) {
            throw BAD_ADDRESS.create(raw);
        }
    }

    static String quote(String raw) {
        return "\"" + raw + "\"";
    }
}
