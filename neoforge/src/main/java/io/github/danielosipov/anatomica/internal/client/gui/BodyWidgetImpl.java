package io.github.danielosipov.anatomica.internal.client.gui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.PartState;
import io.github.danielosipov.anatomica.api.body.PartView;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.body.SlotInfo;
import io.github.danielosipov.anatomica.api.client.BodyWidget;
import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodySchema;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.body.RenderBone;
import io.github.danielosipov.anatomica.core.picking.BodyPicker;
import io.github.danielosipov.anatomica.core.picking.PartSelection;
import io.github.danielosipov.anatomica.core.picking.PickBox;
import io.github.danielosipov.anatomica.core.picking.PickableParts;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import io.github.danielosipov.anatomica.internal.content.DisplayNames;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.inspection.InspectedBodies;
import io.github.danielosipov.anatomica.internal.inspection.InspectionPayloads;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;

/**
 * The body widget (Spec 13, Spike 10): the target drawn upright with its own renderer, posed boxes captured while
 * drawing ({@link PickCapture}), {@link BodyPicker} for the part under the cursor, and a scrollable panel with the
 * part list and the selected part's details. Assumes the screen draws it with an identity GUI pose, as vanilla screens
 * do, so captured GUI coordinates match mouse coordinates.
 */
public final class BodyWidgetImpl extends BodyWidget {
    /** Share of the widget width used by the panel. */
    private static final float PANEL_SHARE = 0.45F;
    private static final int PAD = 4;
    private static final int INDENT = 8;
    /** Blocks of model height that fit the view at zoom 1 (a standing player plus margin). */
    private static final float VIEW_BLOCKS = 2.4F;
    private static final float ZOOM_STEP = 1.1F;
    private static final float MIN_ZOOM = 0.5F;
    private static final float MAX_ZOOM = 4.0F;
    private static final float DEGREES_PER_DRAG_PIXEL = 2.0F;
    private static final float MAX_PITCH = 90.0F;
    /** GUI depth of the model, as vanilla's inventory model. */
    private static final float MODEL_Z = 50.0F;
    /** GUI depth of the outlines: in front of the model. */
    private static final int OUTLINE_Z = 400;

    private static final int COLOR_BACKGROUND = 0xC0101010;
    private static final int COLOR_PANEL = 0xC0202020;
    private static final int COLOR_HOVER = 0xFFFF4040;
    private static final int COLOR_SELECTED = 0xFF40FF40;
    private static final int COLOR_HIGHLIGHT = 0xFFFFD040;
    private static final int COLOR_GHOST = 0xFF707070;
    private static final int ROW_SELECTED = 0x6040FF40;
    private static final int ROW_HOVER = 0x60FF4040;
    private static final int COLOR_TEXT = 0xFFFFFFFF;
    private static final int COLOR_DIM = 0xFFA0A0A0;
    private static final int COLOR_ERROR = 0xFFFF5555;
    private static final int COLOR_WARNING = 0xFFFFAA00;
    private static final int COLOR_OK = 0xFF55FF55;
    private static final int COLOR_REPLACED = 0xFF55FFFF;

    private final Entity target;
    private final PartSelection selection = new PartSelection(PartSelection.Mode.SINGLE);
    private Consumer<SequencedSet<ResourceLocation>> listener = parts -> {};
    private Set<AnatomicaId> highlighted = Set.of();
    private Optional<List<ValidationMessage>> messageOverride = Optional.empty();

    private BodySchema schema;
    private PickableParts pickable;
    private float yaw;
    private float pitch;
    private float zoom = 1.0F;
    private int scroll;
    private boolean pressed;
    private boolean pressedOnModel;
    private boolean dragged;

    private List<PickBox> present = List.of();
    private List<PickBox> ghosts = List.of();
    private List<Line> lines = List.of();
    private Optional<AnatomicaId> hoveredOnModel = Optional.empty();
    private Optional<AnatomicaId> hoveredRow = Optional.empty();

    /** One panel line; {@code part} is set for part-list rows. */
    private record Line(FormattedCharSequence text, int color, int indent, Optional<AnatomicaId> part) {}

    public BodyWidgetImpl(int x, int y, int width, int height, Entity target) {
        super(x, y, width, height, Component.translatable("anatomica.gui.body.narration", target.getDisplayName()));
        if (!(target instanceof Player) && !(target instanceof CorpseEntity)) {
            throw new IllegalArgumentException("Only players and corpses have a body: " + target);
        }
        this.target = target;
    }

    @Override
    public Entity target() {
        return target;
    }

    @Override
    public SelectionMode selectionMode() {
        return selection.mode() == PartSelection.Mode.MULTIPLE ? SelectionMode.MULTIPLE : SelectionMode.SINGLE;
    }

    @Override
    public void setSelectionMode(SelectionMode mode) {
        Objects.requireNonNull(mode, "mode");
        selection.setMode(mode == SelectionMode.MULTIPLE ? PartSelection.Mode.MULTIPLE : PartSelection.Mode.SINGLE);
    }

    @Override
    public SequencedSet<ResourceLocation> selectedParts() {
        SequencedSet<ResourceLocation> result = new LinkedHashSet<>();
        selection.selected().forEach(id -> result.add(IdConvert.toMc(id)));
        return Collections.unmodifiableSequencedSet(result);
    }

    @Override
    public void setSelectedParts(Collection<ResourceLocation> parts) {
        selection.set(parts.stream().map(IdConvert::toCore).toList());
    }

    @Override
    public void setOnSelectionChanged(Consumer<SequencedSet<ResourceLocation>> selectionListener) {
        listener = Objects.requireNonNull(selectionListener, "selectionListener");
    }

    @Override
    public void setHighlightedParts(Set<ResourceLocation> parts) {
        highlighted = parts.stream().map(IdConvert::toCore).collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public void setValidationMessages(List<ValidationMessage> messages) {
        messageOverride = Optional.of(List.copyOf(messages));
    }

    @Override
    public void clearValidationMessages() {
        messageOverride = Optional.empty();
    }

    @Override
    public void release() {
        Minecraft mc = Minecraft.getInstance();
        if (target == mc.player) {
            return;
        }
        // Sent even before the first sync arrived: the server ignores a release without a session.
        InspectedBodies.remove(target.getId());
        ClientPacketListener connection = mc.getConnection();
        InspectionPayloads.Release payload = new InspectionPayloads.Release(target.getId());
        if (connection != null && connection.hasChannel(payload)) {
            PacketDistributor.sendToServer(payload);
        }
    }

    // ---------------------------------------------------------------- layout

    private int panelWidth() {
        return Math.round(width * PANEL_SHARE);
    }

    private int modelRight() {
        return getX() + width - panelWidth();
    }

    private boolean overModel(double mouseX, double mouseY) {
        return mouseX >= getX() && mouseX < modelRight() && mouseY >= getY() && mouseY < getBottom();
    }

    private boolean overPanel(double mouseX, double mouseY) {
        return mouseX >= modelRight() && mouseX < getRight() && mouseY >= getY() && mouseY < getBottom();
    }

    // ---------------------------------------------------------------- rendering

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        BodySchema current = AnatomicaRuntime.body().dataPack(true).schema();
        if (current != schema) {
            schema = current;
            pickable = PickableParts.of(current);
        }
        Optional<BodyView> view = target.isRemoved() ? Optional.empty() : AnatomicaApi.body(target);

        g.fill(getX(), getY(), modelRight(), getBottom(), COLOR_BACKGROUND);
        g.fill(modelRight(), getY(), getRight(), getBottom(), COLOR_PANEL);

        g.enableScissor(getX(), getY(), modelRight(), getBottom());
        List<PickCapture.Captured> captured = target.isRemoved() ? List.of() : drawModel(g);
        buildPickBoxes(captured, view);
        hoveredOnModel = overModel(mouseX, mouseY) ? pick(mouseX, mouseY) : Optional.empty();
        drawOutlines(g);
        g.disableScissor();

        Font font = Minecraft.getInstance().font;
        lines = buildPanel(font, view);
        drawPanel(g, font, mouseX, mouseY);
    }

    private List<PickCapture.Captured> drawModel(GuiGraphics g) {
        float scale = height / VIEW_BLOCKS * zoom;
        float centerX = (getX() + modelRight()) / 2.0F;
        float centerY = getY() + height / 2.0F;
        float standingHeight = EntityType.PLAYER.getHeight();

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(centerX, centerY, MODEL_Z);
        pose.scale(scale, scale, -scale);
        Quaternionf camera = new Quaternionf().rotateX(pitch * Mth.DEG_TO_RAD);
        pose.mulPose(new Quaternionf().rotateZ(Mth.PI).mul(camera).rotateY(yaw * Mth.DEG_TO_RAD));
        pose.translate(0.0F, -standingHeight / 2.0F, 0.0F);

        Lighting.setupForEntityInInventory();
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        dispatcher.overrideCameraOrientation(camera.conjugate(new Quaternionf()).rotateY(Mth.PI));
        dispatcher.setRenderShadow(false);
        Runnable restoreFacing = faceViewer(target);
        PickCapture.begin(target);
        List<PickCapture.Captured> captured;
        try {
            RenderSystem.runAsFancy(() -> dispatcher.render(target, 0.0, 0.0, 0.0, 0.0F, 1.0F, pose,
                    g.bufferSource(), LightTexture.FULL_BRIGHT));
            g.flush();
        } finally {
            captured = PickCapture.end();
            restoreFacing.run();
            dispatcher.setRenderShadow(true);
            pose.popPose();
            Lighting.setupFor3DItems();
        }
        return captured;
    }

    /** Degrees of body yaw at which a living entity faces the GUI viewer, as in vanilla's inventory model. */
    private static final float TOWARDS_VIEWER = 180.0F;

    /**
     * Living targets face the viewer like the inventory model; the widget's yaw rotates the pose instead.
     *
     * @return restores the entity's own rotation
     */
    private static Runnable faceViewer(Entity entity) {
        if (!(entity instanceof LivingEntity living)) {
            return () -> {};
        }
        float bodyRot = living.yBodyRot;
        float yRot = living.getYRot();
        float xRot = living.getXRot();
        float headRot = living.yHeadRot;
        float headRotO = living.yHeadRotO;
        living.yBodyRot = TOWARDS_VIEWER;
        living.setYRot(TOWARDS_VIEWER);
        living.setXRot(0.0F);
        living.yHeadRot = TOWARDS_VIEWER;
        living.yHeadRotO = TOWARDS_VIEWER;
        return () -> {
            living.yBodyRot = bodyRot;
            living.setYRot(yRot);
            living.setXRot(xRot);
            living.yHeadRot = headRot;
            living.yHeadRotO = headRotO;
        };
    }

    private void buildPickBoxes(List<PickCapture.Captured> captured, Optional<BodyView> view) {
        List<PickBox> found = new ArrayList<>();
        List<PickBox> missing = new ArrayList<>();
        Set<RenderBone> markedBones = new HashSet<>();
        for (PickCapture.Captured box : captured) {
            Optional<AnatomicaId> owner = pickable.boneOwner(box.bone());
            if (owner.isEmpty()) {
                continue;
            }
            List<PickBox> into = isMissing(view, owner.get()) ? missing : found;
            into.add(new PickBox(owner.get(), box.toGui(), box.box(), false));
            if (markedBones.add(box.bone())) {
                pickable.markers(box.bone()).forEach((part, marker) ->
                        into.add(new PickBox(part, box.toGui(), marker, true)));
            }
        }
        present = List.copyOf(found);
        ghosts = List.copyOf(missing);
    }

    private static boolean isMissing(Optional<BodyView> view, AnatomicaId part) {
        return view.flatMap(v -> v.part(IdConvert.toMc(part))).map(p -> p.state() == PartState.MISSING).orElse(false);
    }

    /** Present parts first; a missing limb is picked only where nothing else is. */
    private Optional<AnatomicaId> pick(double mouseX, double mouseY) {
        Optional<AnatomicaId> hit = BodyPicker.pick(present, mouseX, mouseY);
        return hit.isPresent() ? hit : BodyPicker.pick(ghosts, mouseX, mouseY);
    }

    private void drawOutlines(GuiGraphics g) {
        Set<AnatomicaId> selected = selection.selected();
        Optional<AnatomicaId> hovered = hoveredOnModel.or(() -> hoveredRow);
        for (PickBox box : ghosts) {
            if (!box.marker()) {
                drawEdges(g, box, COLOR_GHOST);
            }
        }
        for (List<PickBox> boxes : List.of(present, ghosts)) {
            for (PickBox box : boxes) {
                AnatomicaId part = box.part();
                if (hovered.isPresent() && hovered.get().equals(part)) {
                    drawEdges(g, box, COLOR_HOVER);
                } else if (selected.contains(part)) {
                    drawEdges(g, box, COLOR_SELECTED);
                } else if (highlighted.contains(part)) {
                    drawEdges(g, box, COLOR_HIGHLIGHT);
                }
            }
        }
    }

    /** The 12 box edges in screen pixels (pose scaled by 1/guiScale), so lines stay thin at any GUI scale. */
    private static void drawEdges(GuiGraphics g, PickBox box, int color) {
        double guiScale = Minecraft.getInstance().getWindow().getGuiScale();
        var b = box.bounds();
        double[][] corners = new double[8][];
        for (int i = 0; i < 8; i++) {
            double[] p = box.toGui().transformPoint((i & 1) == 0 ? b.minX() : b.maxX(),
                    (i & 2) == 0 ? b.minY() : b.maxY(), (i & 4) == 0 ? b.minZ() : b.maxZ());
            corners[i] = new double[] {p[0] * guiScale, p[1] * guiScale};
        }
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.setIdentity();
        pose.scale((float) (1.0 / guiScale), (float) (1.0 / guiScale), 1.0F);
        for (int i = 0; i < 8; i++) {
            for (int bit = 1; bit < 8; bit <<= 1) {
                if ((i & bit) == 0) {
                    drawLine(g, corners[i], corners[i | bit], color);
                }
            }
        }
        pose.popPose();
    }

    private static void drawLine(GuiGraphics g, double[] from, double[] to, int color) {
        int steps = Math.max(1, (int) Math.round(Math.max(Math.abs(to[0] - from[0]), Math.abs(to[1] - from[1]))));
        for (int step = 0; step <= steps; step++) {
            double t = (double) step / steps;
            int x = (int) Math.round(from[0] + (to[0] - from[0]) * t);
            int y = (int) Math.round(from[1] + (to[1] - from[1]) * t);
            g.fill(x - 1, y - 1, x + 1, y + 1, OUTLINE_Z, color);
        }
    }

    // ---------------------------------------------------------------- panel

    private void drawPanel(GuiGraphics g, Font font, int mouseX, int mouseY) {
        int left = modelRight() + PAD;
        int top = getY() + PAD;
        int lineHeight = font.lineHeight + 1;
        int visible = Math.max(1, (height - 2 * PAD) / lineHeight);
        scroll = Mth.clamp(scroll, 0, Math.max(0, lines.size() - visible));
        hoveredRow = overPanel(mouseX, mouseY) ? rowAt(mouseY, font) : Optional.empty();
        Set<AnatomicaId> selected = selection.selected();

        g.enableScissor(modelRight(), getY(), getRight(), getBottom());
        for (int i = scroll; i < lines.size() && i < scroll + visible; i++) {
            Line line = lines.get(i);
            int y = top + (i - scroll) * lineHeight;
            if (line.part().isPresent()) {
                if (hoveredRow.equals(line.part()) || hoveredOnModel.equals(line.part())) {
                    g.fill(modelRight(), y - 1, getRight(), y + lineHeight - 1, ROW_HOVER);
                } else if (selected.contains(line.part().get())) {
                    g.fill(modelRight(), y - 1, getRight(), y + lineHeight - 1, ROW_SELECTED);
                }
            }
            g.drawString(font, line.text(), left + line.indent() * INDENT, y, line.color());
        }
        g.disableScissor();
    }

    private Optional<AnatomicaId> rowAt(double mouseY, Font font) {
        int lineHeight = font.lineHeight + 1;
        int index = scroll + (int) Math.floor((mouseY - getY() - PAD + 1) / lineHeight);
        return index >= 0 && index < lines.size() ? lines.get(index).part() : Optional.empty();
    }

    private List<Line> buildPanel(Font font, Optional<BodyView> view) {
        List<Line> out = new ArrayList<>();
        int textWidth = panelWidth() - 2 * PAD;
        add(out, font, textWidth, target.getDisplayName().copy().withStyle(ChatFormatting.BOLD), COLOR_TEXT, 0);
        String status = target.isRemoved() ? "anatomica.gui.body.gone"
                : view.isEmpty() || view.get().isAppearanceOnly() ? "anatomica.gui.body.outside" : "anatomica.gui.body.full";
        add(out, font, textWidth, Component.translatable(status), COLOR_DIM, 0);
        List<ValidationMessage> messages = messages();

        SequencedSet<AnatomicaId> selected = selection.selected();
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
            add(out, font, textWidth, Component.translatable("anatomica.gui.body.hint"), COLOR_DIM, 0);
        } else {
            details(out, font, textWidth, selected.getLast(), view, messages);
        }
        List<ValidationMessage> bodyWide = messages.stream()
                .filter(m -> schema.parts().keySet().stream().noneMatch(p -> concerns(m, p))).toList();
        if (!bodyWide.isEmpty()) {
            add(out, font, textWidth, Component.translatable("anatomica.gui.messages"), COLOR_DIM, 0);
            bodyWide.forEach(m -> add(out, font, textWidth, m.text(), severityColor(m), 1));
        }
        return out;
    }

    /** Markers are always listed; inner organs only while their bone owner or one of them is selected. */
    private boolean isListed(AnatomicaId part, Set<AnatomicaId> selected) {
        return pickable.innerOwner(part).map(owner -> selected.contains(owner)
                || pickable.innerParts(owner).stream().anyMatch(selected::contains)).orElse(true);
    }

    private void details(List<Line> out, Font font, int textWidth, AnatomicaId part, Optional<BodyView> view,
            List<ValidationMessage> messages) {
        add(out, font, textWidth, partName(part).copy().withStyle(ChatFormatting.BOLD), COLOR_TEXT, 0);
        Optional<PartDefinition> definition = schema.part(part);
        definition.ifPresent(def -> add(out, font, textWidth, Component.translatable("anatomica.gui.part.kind",
                Component.translatable("anatomica.gui.part.kind." + def.kind().name().toLowerCase(Locale.ROOT))),
                COLOR_DIM, 1));
        if (view.isEmpty() || view.get().isAppearanceOnly()) {
            add(out, font, textWidth, Component.translatable("anatomica.gui.part.unknown"), COLOR_DIM, 1);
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
                            .map(BodyWidgetImpl::implantName).orElse(DisplayNames.implant(
                                    partView.flatMap(PartView::replacementId).orElse(partId), Optional.empty())));
        };
        add(out, font, textWidth, stateText, state == PartState.MISSING ? COLOR_ERROR
                : state == PartState.REPLACED ? COLOR_REPLACED : COLOR_OK, 1);
        partView.flatMap(PartView::origin).filter(o -> !(o instanceof PartOrigin.Self))
                .ifPresent(origin -> add(out, font, textWidth, Component.translatable("anatomica.gui.part.origin",
                        originName(origin)), COLOR_DIM, 1));

        List<SlotInfo> slots = body.slots().values().stream().filter(slot -> slotOnPart(slot.address(), partId, partView, body))
                .toList();
        if (!slots.isEmpty()) {
            add(out, font, textWidth, Component.translatable("anatomica.gui.slots"), COLOR_DIM, 1);
            for (SlotInfo slot : slots) {
                Component occupant = slot.occupant().flatMap(id -> implant(body, id))
                        .map(BodyWidgetImpl::implantName).orElse(Component.translatable("anatomica.gui.slot.free"));
                Component category = slot.category().map(c -> (Component) Component.literal(c.toString()))
                        .orElse(Component.translatable("anatomica.gui.slot.any"));
                add(out, font, textWidth, Component.translatable("anatomica.gui.slot", slotName(slot.address()), category,
                        occupant), slot.isFree() ? COLOR_DIM : COLOR_TEXT, 2);
            }
        }

        Set<AnatomicaId> functions = definition.map(PartDefinition::defaultFunctions).orElse(Set.of());
        if (!functions.isEmpty()) {
            add(out, font, textWidth, Component.translatable("anatomica.gui.functions"), COLOR_DIM, 1);
            for (AnatomicaId function : functions) {
                ResourceLocation id = IdConvert.toMc(function);
                boolean active = body.hasFunction(id);
                add(out, font, textWidth, Component.literal(active ? "+ " : "- ").append(
                        Component.translatableWithFallback(id.toLanguageKey("function"), id.toString())),
                        active ? COLOR_OK : COLOR_ERROR, 2);
            }
        }

        List<ImplantInstance> inactive = body.implants().stream()
                .filter(i -> i.inactive() && slotOnPart(i.address(), partId, partView, body)).toList();
        if (!inactive.isEmpty()) {
            add(out, font, textWidth, Component.translatable("anatomica.gui.inactive"), COLOR_DIM, 1);
            inactive.forEach(i -> add(out, font, textWidth, implantName(i).copy().append(" (")
                    .append(ComponentUtils.formatList(i.inactiveReasons().stream().sorted().toList(), DisplayNames::inactiveReason))
                    .append(")"), COLOR_WARNING, 2));
        }

        List<ValidationMessage> own = messages.stream().filter(m -> concerns(m, part)).toList();
        if (!own.isEmpty()) {
            add(out, font, textWidth, Component.translatable("anatomica.gui.messages"), COLOR_DIM, 1);
            own.forEach(m -> add(out, font, textWidth, m.text(), severityColor(m), 2));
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

    private List<ValidationMessage> messages() {
        return messageOverride.orElseGet(() -> InspectedBodies.get(target.getId())
                .map(InspectedBodies.Inspected::messages).orElse(List.of()));
    }

    /** Validation arguments name parts as {@code ns:path} and part slots as {@code ns:path#slot}. */
    private static boolean concerns(ValidationMessage message, AnatomicaId part) {
        String id = part.toString();
        return message.args().stream().anyMatch(arg -> arg.equals(id) || arg.startsWith(id + "#"));
    }

    private static int severityColor(ValidationMessage message) {
        return message.isError() ? COLOR_ERROR : COLOR_WARNING;
    }

    private static void add(List<Line> out, Font font, int width, Component text, int color, int indent) {
        for (FormattedCharSequence wrapped : font.split(text, Math.max(1, width - indent * INDENT))) {
            out.add(new Line(wrapped, color, indent, Optional.empty()));
        }
    }

    // ---------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!active || !visible || button != 0 || !clicked(mouseX, mouseY)) {
            return false;
        }
        pressed = true;
        pressedOnModel = overModel(mouseX, mouseY);
        dragged = false;
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (!pressed || button != 0) {
            return false;
        }
        dragged = true;
        if (pressedOnModel) {
            yaw += (float) dragX * DEGREES_PER_DRAG_PIXEL;
            pitch = Mth.clamp(pitch - (float) dragY * DEGREES_PER_DRAG_PIXEL, -MAX_PITCH, MAX_PITCH);
        }
        return true;
    }

    /** Selects on release so that a drag (rotation) never changes the selection. */
    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (!pressed || button != 0) {
            return false;
        }
        pressed = false;
        if (dragged) {
            return true;
        }
        boolean changed = false;
        if (overModel(mouseX, mouseY)) {
            changed = selection.click(pick(mouseX, mouseY), Screen.hasShiftDown());
        } else if (overPanel(mouseX, mouseY)) {
            Optional<AnatomicaId> row = rowAt(mouseY, Minecraft.getInstance().font);
            changed = row.isPresent() && selection.click(row, Screen.hasShiftDown());
        }
        if (changed) {
            listener.accept(selectedParts());
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (overModel(mouseX, mouseY)) {
            zoom = Mth.clamp(scrollY > 0 ? zoom * ZOOM_STEP : zoom / ZOOM_STEP, MIN_ZOOM, MAX_ZOOM);
            return true;
        }
        if (overPanel(mouseX, mouseY)) {
            scroll -= (int) Math.signum(scrollY);
            return true;
        }
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, createNarrationMessage());
    }

    @Override
    public void playDownSound(SoundManager handler) {
        // Clicks select parts and drags rotate; a button click sound on every press would be noise.
    }
}
