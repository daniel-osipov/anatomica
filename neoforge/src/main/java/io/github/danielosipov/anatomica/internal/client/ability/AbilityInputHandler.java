package io.github.danielosipov.anatomica.internal.client.ability;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.ability.HotkeyMatcher;
import io.github.danielosipov.anatomica.internal.client.AnatomicaKeyMappings;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

/** Routes keys, mouse buttons and the wheel to the radial menu, the hotkeys and the zoom, in this order (Spike 19). */
public final class AbilityInputHandler {
    private AbilityInputHandler() {}

    /** Fires after the key mappings have seen the key. */
    public static void onKey(InputEvent.Key event) {
        InputConstants.Key key = InputConstants.getKey(event.getKey(), event.getScanCode());
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            ClientKeys.released(key);
            HeldKeys.released(key);
        } else {
            ClientKeys.drainAll();
        }
        if (event.getAction() != GLFW.GLFW_REPEAT && inGame()) {
            handle(key, event.getAction() == GLFW.GLFW_PRESS, event.getModifiers());
        }
    }

    /** Fires before the key mappings see the button. A release is never cancelled, or a mapping would stay down. */
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        boolean press = event.getAction() == GLFW.GLFW_PRESS;
        if (!press) {
            HeldKeys.released(InputConstants.Type.MOUSE.getOrCreate(event.getButton()));
        }
        if (!inGame()) {
            return;
        }
        if (handle(InputConstants.Type.MOUSE.getOrCreate(event.getButton()), press, event.getModifiers()) && press) {
            event.setCanceled(true);
        }
    }

    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        int steps = (int) Math.signum(event.getScrollDeltaY());
        if (inGame() && (RadialMenu.isOpen() ? RadialMenu.onScroll(steps) : ZoomController.onScroll(steps))) {
            event.setCanceled(true);
        }
    }

    public static void onScreenOpening(ScreenEvent.Opening event) {
        // Esc opens the pause menu before its key event; losing the focus opens the same screen.
        if (event.getNewScreen() instanceof PauseScreen && RadialMenu.isOpen()
                && Minecraft.getInstance().isWindowActive()) {
            event.setCanceled(true);
        } else {
            RadialMenu.onScreenOpened();
        }
    }

    public static void onClientTickPre(ClientTickEvent.Pre event) {
        ClientKeys.drainAll();
        HeldKeys.tick();
        while (AnatomicaKeyMappings.RADIAL.consumeClick()) {
            // the menu reacts to the key events; repeated clicks of a held key must not reopen it
        }
        RadialMenu.tick();
        ZoomController.tick();
    }

    private static boolean inGame() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.screen == null && mc.getOverlay() == null;
    }

    /** @return whether the press is used up */
    private static boolean handle(InputConstants.Key key, boolean press, int modifiers) {
        if (!press) {
            RadialMenu.onRelease(key);
            return false;
        }
        Optional<Hotkey> hotkey = ClientKeys.hotkey(key, modifiers);
        if (RadialMenu.isOpen()) {
            RadialMenu.onPress(key, hotkey);
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player.isSpectator() || !mc.player.isAlive() || !mc.mouseHandler.isMouseGrabbed()
                || InputConstants.isKeyDown(mc.getWindow().getWindow(), GLFW.GLFW_KEY_F3)) {
            return false;
        }
        if (AnatomicaKeyMappings.RADIAL.isActiveAndMatches(key)) {
            return RadialMenu.open();
        }
        HeldKeys.pressRegistered(key);
        return hotkey.isPresent() && trigger(key, hotkey.get());
    }

    private static boolean trigger(InputConstants.Key key, Hotkey pressed) {
        List<ClientAbilities.Entry> assigned = ClientAbilities.groups(Minecraft.getInstance().player).stream()
                .flatMap(List::stream).filter(entry -> entry.hotkey().isPresent()).toList();
        List<ClientAbilities.Entry> matches = HotkeyMatcher.match(pressed, assigned, entry -> entry.hotkey().orElseThrow());
        matches.stream().filter(entry -> entry.zoom().isEmpty())
                .forEach(entry -> HeldKeys.pressHotkey(key, entry.instanceId(), IdConvert.toMc(entry.id())));
        ZoomController.press(matches.stream().filter(entry -> entry.zoom().isPresent()).toList());
        // The combination is taken from its key's own mapping, such as the inventory for Ctrl+E.
        if (key.getType() != InputConstants.Type.MOUSE
                && matches.stream().anyMatch(entry -> entry.hotkey().orElseThrow().hasModifiers())) {
            ClientKeys.swallow(key);
        }
        return !matches.isEmpty();
    }
}
