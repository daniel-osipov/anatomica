package io.github.danielosipov.anatomica.internal.client.ability;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.AbilityDefinition;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.ability.HotkeyPolicy;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.radial.RadialLayout;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.client.AnatomicaClientConfig;
import io.github.danielosipov.anatomica.internal.client.AnatomicaKeyMappings;
import io.github.danielosipov.anatomica.internal.content.DisplayNames;
import io.github.danielosipov.anatomica.internal.content.ItemServiceImpl;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.lwjgl.glfw.GLFW;

/**
 * The radial ability menu (Spec 8.3): keybind abilities and zooms in a circle, drawn without textures. It is a GUI
 * layer and no {@code Screen}, so the player keeps moving while it is open (Spike 19). Left click uses the entry under
 * the pointer, right click clears its hotkey, any other key or button becomes its hotkey.
 */
public final class RadialMenu {
    private static final ResourceLocation LAYER =
            ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "radial_menu");
    private static final int RADIUS = 84;
    private static final double DEAD_ZONE = 24.0;
    private static final int BOX = 24;
    private static final int ICON = 16;
    private static final int LINE = 10;
    /** Width of the text inside the circle. */
    private static final int TEXT_WIDTH = 2 * (RADIUS - BOX);
    private static final int COOLDOWN_DOTS = 24;
    private static final int COOLDOWN_RADIUS = BOX / 2 + 4;
    private static final int COLOR_IDLE = 0x80000000;
    private static final int COLOR_HOVER = 0xC0606060;
    private static final int COLOR_SHADE = 0xA0202020;
    private static final int COLOR_ON = 0xFF40C040;
    private static final int COLOR_COOLDOWN = 0xFFE0A030;
    private static final int COLOR_TEXT = 0xFFFFFF;
    private static final int COLOR_DIM = 0xAAAAAA;
    /** Items are drawn above the GUI; the shade over an icon has to be too. */
    private static final float ABOVE_ITEMS = 200.0F;

    /** How the menu key works. */
    public enum Mode {
        /** Open while the key is held; releasing it uses the entry under the pointer. */
        HOLD,
        /** One press opens, the next one closes. */
        TOGGLE
    }

    private static boolean open;
    private static int page;
    /** The entry that was just used or assigned; releasing the key over it does nothing more. */
    private static ClientAbilities.Entry handled;
    private static Component message;

    private RadialMenu() {}

    static boolean isOpen() {
        return open;
    }

    static boolean open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) {
            return false;
        }
        open = true;
        page = 0;
        handled = null;
        message = null;
        mc.mouseHandler.releaseMouse();
        return true;
    }

    /** Grabbing the mouse also resumes the sounds that Esc paused in singleplayer. */
    private static void close() {
        open = false;
        Minecraft.getInstance().mouseHandler.grabMouse();
    }

    /** A screen takes over the pointer. */
    static void onScreenOpened() {
        open = false;
    }

    static void tick() {
        if (!open) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || mc.mouseHandler.isMouseGrabbed()) {
            open = false;
        } else if (!mc.player.isAlive() || mc.player.isSpectator() || mc.options.hideGui
                || (mode() == Mode.HOLD && !ClientKeys.isDown(AnatomicaKeyMappings.RADIAL.getKey()))) {
            close();
        }
    }

    static boolean onScroll(int steps) {
        page = RadialLayout.turn(page, pages(Minecraft.getInstance().player).size(), -steps);
        return true;
    }

    static void onRelease(InputConstants.Key key) {
        if (!open || mode() != Mode.HOLD || !AnatomicaKeyMappings.RADIAL.getKey().equals(key)) {
            return;
        }
        // Losing the focus releases every key; that is no choice of the player.
        if (Minecraft.getInstance().isWindowActive()) {
            hovered().filter(entry -> !entry.same(handled)).ifPresent(ClientAbilities::use);
        }
        close();
    }

    static void onPress(InputConstants.Key key, Optional<Hotkey> pressed) {
        if (key.getType() == InputConstants.Type.KEYSYM && key.getValue() == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return;
        }
        if (AnatomicaKeyMappings.RADIAL.getKey().equals(key)) {
            if (mode() == Mode.TOGGLE) {
                close();
            }
            return;
        }
        Optional<ClientAbilities.Entry> target = hovered();
        if (target.isEmpty()) {
            return;
        }
        ClientAbilities.Entry entry = target.get();
        if (key.getType() == InputConstants.Type.MOUSE && key.getValue() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            ClientAbilities.use(entry);
            handled = entry;
            if (mode() == Mode.TOGGLE) {
                close();
            }
        } else if (key.getType() == InputConstants.Type.MOUSE && key.getValue() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            assign(entry, Optional.empty());
        } else if (pressed.isPresent()) {
            assignPressed(entry, key, pressed.get());
        }
    }

    private static void assignPressed(ClientAbilities.Entry entry, InputConstants.Key key, Hotkey hotkey) {
        HotkeyPolicy.Check check = HotkeyPolicy.check(hotkey, ClientKeys.mappings());
        if (check.verdict() == HotkeyPolicy.Verdict.RESERVED) {
            return; // movement works on, and nothing else of it is for the menu
        }
        if (key.getType() != InputConstants.Type.MOUSE) {
            ClientKeys.swallow(key);
        }
        if (check.ok()) {
            assign(entry, Optional.of(hotkey));
            return;
        }
        handled = entry;
        message = Component.translatable(check.verdict() == HotkeyPolicy.Verdict.NEEDS_MODIFIER
                ? "screen.anatomica.radial_menu.needs_modifier" : "screen.anatomica.radial_menu.taken",
                ClientKeys.name(hotkey), check.conflict().orElse("")).withStyle(ChatFormatting.RED);
    }

    private static void assign(ClientAbilities.Entry entry, Optional<Hotkey> hotkey) {
        ClientAbilities.assign(entry, hotkey);
        handled = entry;
        message = null;
    }

    private static Mode mode() {
        return AnatomicaClientConfig.RADIAL_MODE.get();
    }

    private static List<List<ClientAbilities.Entry>> pages(LocalPlayer player) {
        return RadialLayout.pages(ClientAbilities.groups(player), AnatomicaClientConfig.RADIAL_ENTRIES_PER_PAGE.get());
    }

    /** The entries of the current page; implants may have disappeared since it was chosen. */
    private static List<ClientAbilities.Entry> entries(List<List<ClientAbilities.Entry>> pages) {
        page = Math.max(0, Math.min(page, pages.size() - 1));
        return pages.isEmpty() ? List.of() : pages.get(page);
    }

    private static Optional<ClientAbilities.Entry> hovered() {
        return hovered(entries(pages(Minecraft.getInstance().player)));
    }

    private static Optional<ClientAbilities.Entry> hovered(List<ClientAbilities.Entry> entries) {
        Minecraft mc = Minecraft.getInstance();
        double scale = mc.getWindow().getGuiScale();
        double dx = (mc.mouseHandler.xpos() * mc.getWindow().getWidth() / mc.getWindow().getScreenWidth()
                - mc.getWindow().getWidth() / 2.0) / scale;
        double dy = (mc.mouseHandler.ypos() * mc.getWindow().getHeight() / mc.getWindow().getScreenHeight()
                - mc.getWindow().getHeight() / 2.0) / scale;
        int sector = RadialLayout.sector(dx, dy, entries.size(), DEAD_ZONE);
        return sector == RadialLayout.NONE ? Optional.empty() : Optional.of(entries.get(sector));
    }

    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(LAYER, (g, delta) -> render(g));
    }

    /** The crosshair would lie on the text in the middle. */
    public static void onRenderGuiLayerPre(RenderGuiLayerEvent.Pre event) {
        if (open && event.getName().equals(VanillaGuiLayers.CROSSHAIR)) {
            event.setCanceled(true);
        }
    }

    private static void render(GuiGraphics g) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!open || player == null) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int cx = g.guiWidth() / 2;
        int cy = g.guiHeight() / 2;
        List<List<ClientAbilities.Entry>> pages = pages(player);
        List<ClientAbilities.Entry> entries = entries(pages);
        Optional<ClientAbilities.Entry> hovered = hovered(entries);
        if (hovered.isEmpty() || !hovered.get().same(handled)) {
            handled = null;
            message = null;
        }
        long now = player.level().getGameTime();
        for (int i = 0; i < entries.size(); i++) {
            double angle = RadialLayout.angle(i, entries.size());
            renderEntry(g, font, entries.get(i), cx + (int) Math.round(Math.cos(angle) * RADIUS),
                    cy + (int) Math.round(Math.sin(angle) * RADIUS), entries.get(i).same(hovered.orElse(null)), now);
        }
        List<Component> lines = entries.isEmpty()
                ? List.of(Component.translatable("screen.anatomica.radial_menu.empty"))
                : hovered.map(entry -> details(player, entry, now)).orElse(hints());
        renderLines(g, font, lines, cx, cy);
        if (pages.size() > 1) {
            g.drawCenteredString(font, Component.translatable("screen.anatomica.radial_menu.page", page + 1, pages.size()),
                    cx, cy + RADIUS + BOX, COLOR_DIM);
        }
    }

    private static void renderEntry(GuiGraphics g, Font font, ClientAbilities.Entry entry, int x, int y,
            boolean hovered, long now) {
        int half = BOX / 2;
        g.fill(x - half, y - half, x + half, y + half, hovered ? COLOR_HOVER : COLOR_IDLE);
        if (entry.on().orElse(false)) {
            g.renderOutline(x - half, y - half, BOX, BOX, COLOR_ON);
        }
        g.renderItem(ItemServiceImpl.INSTANCE.createImplant(IdConvert.toMc(entry.instance().implantId()),
                entry.instance().variant()), x - ICON / 2, y - ICON / 2);
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, ABOVE_ITEMS);
        if (!entry.inactiveReasons().isEmpty()) {
            g.fill(x - half + 1, y - half + 1, x + half - 1, y + half - 1, COLOR_SHADE);
        }
        int dots = (int) Math.ceil(COOLDOWN_DOTS * entry.cooldownFraction(now));
        for (int i = 0; i < dots; i++) {
            double angle = RadialLayout.angle(i, COOLDOWN_DOTS);
            int dotX = x + (int) Math.round(Math.cos(angle) * COOLDOWN_RADIUS);
            int dotY = y + (int) Math.round(Math.sin(angle) * COOLDOWN_RADIUS);
            g.fill(dotX - 1, dotY - 1, dotX + 1, dotY + 1, COLOR_COOLDOWN);
        }
        entry.hotkey().ifPresent(key -> g.drawCenteredString(font, ClientKeys.name(key), x, y + half - LINE + 2,
                COLOR_TEXT));
        g.pose().popPose();
    }

    private static List<Component> hints() {
        return List.of(
                Component.translatable(mode() == Mode.HOLD ? "screen.anatomica.radial_menu.hint.hold"
                        : "screen.anatomica.radial_menu.hint.toggle"),
                Component.translatable("screen.anatomica.radial_menu.hint.assign"),
                Component.translatable("screen.anatomica.radial_menu.hint.clear"));
    }

    private static List<Component> details(LocalPlayer player, ClientAbilities.Entry entry, long now) {
        List<Component> lines = new ArrayList<>();
        MutableComponent name = DisplayNames.ability(IdConvert.toMc(entry.id())).copy().withStyle(ChatFormatting.BOLD);
        lines.add(entry.on().<Component>map(on -> name.append(" ").append(toggleState(on))).orElse(name));
        lines.add(DisplayNames.implant(IdConvert.toMc(entry.instance().implantId()), entry.instance().variant()));
        BodyEvaluator.hostPart(entry.instance(), player.getData(BodyAttachments.BODY).implants())
                .ifPresent(part -> lines.add(DisplayNames.bodyPart(IdConvert.toMc(part)).copy()
                        .withStyle(ChatFormatting.GRAY)));
        for (Map.Entry<AnatomicaId, Double> cost : entry.ability().map(AbilityDefinition::costs).orElse(Map.of())
                .entrySet()) {
            lines.add(Component.translatable("screen.anatomica.radial_menu.cost",
                    String.format(Locale.ROOT, "%.0f", cost.getValue()),
                    DisplayNames.resource(IdConvert.toMc(cost.getKey()))).withStyle(ChatFormatting.GRAY));
        }
        long remaining = entry.cooldownRemaining(now);
        if (remaining > 0L) {
            lines.add(Component.literal(seconds(remaining)).withStyle(ChatFormatting.GRAY));
        }
        Set<AnatomicaId> reasons = entry.inactiveReasons();
        if (!reasons.isEmpty()) {
            MutableComponent line = Component.empty().withStyle(ChatFormatting.RED);
            for (AnatomicaId reason : reasons) {
                line.append(line.getSiblings().isEmpty() ? "" : ", ")
                        .append(DisplayNames.inactiveReason(IdConvert.toMc(reason)));
            }
            lines.add(line);
        }
        if (message != null) {
            lines.add(message);
        }
        return lines;
    }

    /** ON or OFF, as in the HUD. */
    public static Component toggleState(boolean on) {
        return Component.translatable(on ? "anatomica.toggle.on" : "anatomica.toggle.off")
                .withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY);
    }

    /** A duration such as {@code 2.5s}. */
    public static String seconds(long ticks) {
        return String.format(Locale.ROOT, "%.1fs", ticks / (double) SharedConstants.TICKS_PER_SECOND);
    }

    private static void renderLines(GuiGraphics g, Font font, List<Component> lines, int cx, int cy) {
        List<FormattedCharSequence> wrapped = lines.stream().flatMap(line -> font.split(line, TEXT_WIDTH).stream())
                .toList();
        int y = cy - wrapped.size() * LINE / 2;
        for (FormattedCharSequence line : wrapped) {
            g.drawCenteredString(font, line, cx, y, COLOR_TEXT);
            y += LINE;
        }
    }
}
