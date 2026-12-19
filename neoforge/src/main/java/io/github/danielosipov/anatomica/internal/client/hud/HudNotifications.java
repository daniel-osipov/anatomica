package io.github.danielosipov.anatomica.internal.client.hud;

import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.client.HudElement;
import io.github.danielosipov.anatomica.api.notification.Notification;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.HudConfig;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.hud.NotificationQueue;
import io.github.danielosipov.anatomica.core.runtime.InactiveDiff;
import io.github.danielosipov.anatomica.internal.client.AnatomicaClientConfig;
import io.github.danielosipov.anatomica.internal.client.ability.ClientAbilities;
import io.github.danielosipov.anatomica.internal.content.DisplayNames;
import io.github.danielosipov.anatomica.internal.content.ItemServiceImpl;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.lang.ref.WeakReference;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Notifications at the end of the HUD, and those Anatomica sends itself when an implant fails or works again. */
public final class HudNotifications implements HudElement {
    static final HudNotifications INSTANCE = new HudNotifications();

    private static final int ICON = 16;
    private static final int GAP = 2;
    private static final int ALPHA = 0xFF000000;
    private static final int COLOR_TEXT = 0xFFFFFF;

    private static final NotificationQueue<Notification> QUEUE = new NotificationQueue<>();
    /** The player whose body was synced last; a new one (login, respawn) starts without a comparison. */
    private static WeakReference<Player> synced = new WeakReference<>(null);

    private HudNotifications() {}

    public static void show(Notification notification) {
        HudConfig config = ClientAbilities.pack().model(ModelSections.HUD);
        QUEUE.add(notification, config.notificationTicks(), config.maxNotifications());
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Minecraft.getInstance().isPaused()) {
            QUEUE.tick();
        }
    }

    public static void reset() {
        QUEUE.clear();
        synced = new WeakReference<>(null);
    }

    /** Compares two successive syncs of the local player's body. */
    public static void onOwnerBody(Player player, BodyState before, BodyState after) {
        boolean first = synced.get() != player;
        synced = new WeakReference<>(player);
        if (first || !AnatomicaClientConfig.NOTIFY_INACTIVE.get()) {
            return;
        }
        for (InactiveDiff.Change change : InactiveDiff.between(before, after)) {
            ImplantInstanceRecord inst = after.implants().get(change.instanceId());
            ResourceLocation id = IdConvert.toMc(inst.implantId());
            Component name = DisplayNames.implant(id, inst.variant());
            MutableComponent text = change.reason().map(reason -> Component.translatable(
                    "anatomica.notification.inactive", name, DisplayNames.inactiveReason(IdConvert.toMc(reason)))
                    .withStyle(ChatFormatting.RED)).orElseGet(() ->
                    Component.translatable("anatomica.notification.active", name).withStyle(ChatFormatting.GREEN));
            show(new Notification(ItemServiceImpl.INSTANCE.createImplant(id, inst.variant()), text, COLOR_TEXT));
        }
    }

    @Override
    public boolean isVisible(BodyView body) {
        return !QUEUE.entries().isEmpty();
    }

    private static int iconWidth(Notification notification) {
        return notification.icon().isEmpty() ? 0 : ICON + GAP;
    }

    private static int rowHeight(Notification notification) {
        return notification.icon().isEmpty() ? Minecraft.getInstance().font.lineHeight : ICON;
    }

    @Override
    public int width(BodyView body) {
        Font font = Minecraft.getInstance().font;
        return QUEUE.entries().stream().mapToInt(n -> iconWidth(n) + font.width(n.text())).max().orElse(0);
    }

    @Override
    public int height(BodyView body) {
        return QUEUE.entries().stream().mapToInt(n -> rowHeight(n) + GAP).sum() - GAP;
    }

    @Override
    public void render(GuiGraphics g, BodyView body, int x, int y, int width) {
        Font font = Minecraft.getInstance().font;
        for (Notification notification : QUEUE.entries()) {
            int height = rowHeight(notification);
            if (!notification.icon().isEmpty()) {
                g.renderItem(notification.icon(), x, y);
            }
            g.drawString(font, notification.text(), x + iconWidth(notification), y + (height - font.lineHeight + 1) / 2,
                    ALPHA | notification.color());
            y += height + GAP;
        }
    }
}
