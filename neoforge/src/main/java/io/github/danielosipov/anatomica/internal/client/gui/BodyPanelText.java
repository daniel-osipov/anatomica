package io.github.danielosipov.anatomica.internal.client.gui;

import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.PartState;
import io.github.danielosipov.anatomica.api.body.PartView;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.body.SlotInfo;
import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.picking.PickableParts;
import io.github.danielosipov.anatomica.internal.content.DisplayNames;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;

/**
 * The text of {@link BodyWidgetImpl}'s panel: the part list, the selected part's details and body-wide messages,
 * wrapped to the panel's width. One instance builds one frame's lines.
 */
final class BodyPanelText {
    static final int INDENT = 8;

    private static final int COLOR_TEXT = 0xFFFFFFFF;
    private static final int COLOR_DIM = 0xFFA0A0A0;
    private static final int COLOR_ERROR = 0xFFFF5555;
    private static final int COLOR_WARNING = 0xFFFFAA00;
    private static final int COLOR_OK = 0xFF55FF55;
    private static final int COLOR_REPLACED = 0xFF55FFFF;

    /** One panel line; {@code part} is set for part-list rows. */
    record Line(FormattedCharSequence text, int color, int indent, Optional<AnatomicaId> part) {}

    private final Font font;
    private final int width;
    private final BodySchema schema;
    private final PickableParts pickable;
    private final Optional<BodyView> view;
    private final List<ValidationMessage> messages;
    private final List<Line> out = new ArrayList<>();

    BodyPanelText(Font font, int width, BodySchema schema, PickableParts pickable, Optional<BodyView> view,
            List<ValidationMessage> messages) {
        this.font = font;
        this.width = width;
        this.schema = schema;
        this.pickable = pickable;
        this.view = view;
        this.messages = messages;
    }

    List<Line> build(Entity target, SequencedSet<AnatomicaId> selected) {
        add(target.getDisplayName().copy().withStyle(ChatFormatting.BOLD), COLOR_TEXT, 0);
        String status = target.isRemoved() ? "anatomica.gui.body.gone"
                : view.isEmpty() || view.get().isAppearanceOnly() ? "anatomica.gui.body.outside" : "anatomica.gui.body.full";
        add(Component.translatable(status), COLOR_DIM, 0);

        for (AnatomicaId part : pickable.listOrder()) {
            if (!isListed(part, selected)) {
                continue;
            }
            MutableComponent row = partName(part).copy();
            int color = COLOR_TEXT;
            Optional<PartView> partView = view.flatMap(v -> v.part(IdConvert.toMc(part)));
            if (partView.isPresent() && partView.get().state() == PartState.MISSING) {
                row.append(" ").append(Component.translatable("anatomica.gui.part.missing"));
                color = COLOR_ERROR;
            } else if (partView.isPresent() && partView.get().state() == PartState.REPLACED) {
                color = COLOR_REPLACED;
            }
            if (messages.stream().anyMatch(m -> m.isError() && concerns(m, part))) {
                row.append(Component.literal(" !").withStyle(ChatFormatting.RED));
            }
            out.add(new Line(row.getVisualOrderText(), color, pickable.depth(part), Optional.of(part)));
        }

        out.add(new Line(FormattedCharSequence.EMPTY, COLOR_TEXT, 0, Optional.empty()));
        if (selected.isEmpty()) {
            add(Component.translatable("anatomica.gui.body.hint"), COLOR_DIM, 0);
        } else {
            details(selected.getLast());
        }
        List<ValidationMessage> bodyWide = messages.stream()
                .filter(m -> schema.parts().keySet().stream().noneMatch(p -> concerns(m, p))).toList();
        if (!bodyWide.isEmpty()) {
            add(Component.translatable("anatomica.gui.messages"), COLOR_DIM, 0);
            bodyWide.forEach(m -> add(m.text(), severityColor(m), 1));
        }
        return out;
    }

    /** Markers are always listed; inner organs only while their bone owner or one of them is selected. */
    private boolean isListed(AnatomicaId part, Set<AnatomicaId> selected) {
        return pickable.innerOwner(part).map(owner -> selected.contains(owner)
                || pickable.innerParts(owner).stream().anyMatch(selected::contains)).orElse(true);
    }

    private void details(AnatomicaId part) {
        add(partName(part).copy().withStyle(ChatFormatting.BOLD), COLOR_TEXT, 0);
        Optional<PartDefinition> definition = schema.part(part);
        definition.ifPresent(def -> add(Component.translatable("anatomica.gui.part.kind",
                Component.translatable("anatomica.gui.part.kind." + def.kind().name().toLowerCase(Locale.ROOT))),
                COLOR_DIM, 1));
        if (view.isEmpty() || view.get().isAppearanceOnly()) {
            add(Component.translatable("anatomica.gui.part.unknown"), COLOR_DIM, 1);
            return;
        }
        BodyView body = view.get();
        ResourceLocation partId = IdConvert.toMc(part);
        Optional<PartView> partView = body.part(partId);
        PartState state = partView.map(PartView::state).orElse(PartState.NATURAL);
        Component stateText = switch (state) {
            case NATURAL -> Component.translatable("anatomica.gui.part.natural");
            case MISSING -> Component.translatable("anatomica.gui.part.missing");
            case REPLACED -> Component.translatable("anatomica.gui.part.replaced",
                    partView.flatMap(PartView::replacementInstanceId).flatMap(id -> implant(body, id))
                            .map(BodyPanelText::implantName).orElse(DisplayNames.implant(
                                    partView.flatMap(PartView::replacementId).orElse(partId), Optional.empty())));
        };
        add(stateText, state == PartState.MISSING ? COLOR_ERROR
                : state == PartState.REPLACED ? COLOR_REPLACED : COLOR_OK, 1);
        partView.flatMap(PartView::origin).filter(o -> !(o instanceof PartOrigin.Self))
                .ifPresent(origin -> add(Component.translatable("anatomica.gui.part.origin",
                        originName(origin)), COLOR_DIM, 1));

        List<SlotInfo> slots = body.slots().values().stream().filter(slot -> slotOnPart(slot.address(), partId, partView, body))
                .toList();
        if (!slots.isEmpty()) {
            add(Component.translatable("anatomica.gui.slots"), COLOR_DIM, 1);
            for (SlotInfo slot : slots) {
                Component occupant = slot.occupant().flatMap(id -> implant(body, id))
                        .map(BodyPanelText::implantName).orElse(Component.translatable("anatomica.gui.slot.free"));
                Component category = slot.category().map(c -> (Component) Component.literal(c.toString()))
                        .orElse(Component.translatable("anatomica.gui.slot.any"));
                add(Component.translatable("anatomica.gui.slot", slotName(slot.address()), category,
                        occupant), slot.isFree() ? COLOR_DIM : COLOR_TEXT, 2);
            }
        }

        Set<AnatomicaId> functions = definition.map(PartDefinition::defaultFunctions).orElse(Set.of());
        if (!functions.isEmpty()) {
            add(Component.translatable("anatomica.gui.functions"), COLOR_DIM, 1);
            for (AnatomicaId function : functions) {
                ResourceLocation id = IdConvert.toMc(function);
                boolean active = body.hasFunction(id);
                add(Component.literal(active ? "+ " : "- ").append(
                        Component.translatableWithFallback(id.toLanguageKey("function"), id.toString())),
                        active ? COLOR_OK : COLOR_ERROR, 2);
            }
        }

        List<ImplantInstance> inactive = body.implants().stream()
                .filter(i -> i.inactive() && slotOnPart(i.address(), partId, partView, body)).toList();
        if (!inactive.isEmpty()) {
            add(Component.translatable("anatomica.gui.inactive"), COLOR_DIM, 1);
            inactive.forEach(i -> add(implantName(i).copy().append(" (")
                    .append(ComponentUtils.formatList(i.inactiveReasons().stream().sorted().toList(), DisplayNames::inactiveReason))
                    .append(")"), COLOR_WARNING, 2));
        }

        List<ValidationMessage> own = messages.stream().filter(m -> concerns(m, part)).toList();
        if (!own.isEmpty()) {
            add(Component.translatable("anatomica.gui.messages"), COLOR_DIM, 1);
            own.forEach(m -> add(m.text(), severityColor(m), 2));
        }
    }

    /** A slot or address on this part, or on the replacement installed in it. */
    private static boolean slotOnPart(SlotAddress address, ResourceLocation part, Optional<PartView> partView,
            BodyView body) {
        return switch (address) {
            case SlotAddress.PartTarget target -> target.partId().equals(part);
            case SlotAddress.PartSlot slot -> slot.partId().equals(part);
            case SlotAddress.ImplantSlot slot -> partView.flatMap(PartView::replacementInstanceId)
                    .filter(slot.hostInstanceId()::equals).isPresent()
                    || implant(body, slot.hostInstanceId()).filter(host -> slotOnPart(host.address(), part, partView, body))
                            .isPresent();
        };
    }

    private static Optional<ImplantInstance> implant(BodyView body, UUID instanceId) {
        return body.implants().stream().filter(i -> i.instanceId().equals(instanceId)).findFirst();
    }

    private static Component slotName(SlotAddress address) {
        return Component.literal(switch (address) {
            case SlotAddress.PartTarget target -> target.partId().getPath();
            case SlotAddress.PartSlot slot -> slot.slotId();
            case SlotAddress.ImplantSlot slot -> slot.slotId();
        });
    }

    private static Component partName(AnatomicaId part) {
        return DisplayNames.bodyPart(IdConvert.toMc(part));
    }

    private static Component implantName(ImplantInstance implant) {
        return DisplayNames.implant(implant.implantId(), implant.variant());
    }

    private static Component originName(PartOrigin origin) {
        return switch (origin) {
            case PartOrigin.Self self -> Component.empty();
            case PartOrigin.PlayerOrigin player -> Component.literal(player.playerName().orElse(player.playerId().toString()));
            case PartOrigin.MobOrigin mob -> Component.translatable(mob.entityTypeId().toLanguageKey("entity"));
        };
    }

    /** Validation arguments name parts as {@code ns:path} and part slots as {@code ns:path#slot}. */
    private static boolean concerns(ValidationMessage message, AnatomicaId part) {
        String id = part.toString();
        return message.args().stream().anyMatch(arg -> arg.equals(id) || arg.startsWith(id + "#"));
    }

    private static int severityColor(ValidationMessage message) {
        return message.isError() ? COLOR_ERROR : COLOR_WARNING;
    }

    private void add(Component text, int color, int indent) {
        for (FormattedCharSequence wrapped : font.split(text, Math.max(1, width - indent * INDENT))) {
            out.add(new Line(wrapped, color, indent, Optional.empty()));
        }
    }
}
