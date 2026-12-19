package io.github.danielosipov.anatomica.internal.client.ability;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.ability.HotkeyPolicy;
import io.github.danielosipov.anatomica.internal.client.AnatomicaKeyMappings;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

/** Bridges {@link Hotkey}s to the game's keys and key mappings (Spike 19). */
public final class ClientKeys {
    /** Keys {@code KeyboardHandler} handles itself; no key mapping reserves them. */
    private static final int[] HARD_CODED = {GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_F1, GLFW.GLFW_KEY_F3, GLFW.GLFW_KEY_F4};

    /** Keys held down whose use the game must not notice. */
    private static final Set<InputConstants.Key> SWALLOWED = new HashSet<>();

    private ClientKeys() {}

    /** The hotkey a key event stands for; empty for modifier keys and unknown keys. */
    static Optional<Hotkey> hotkey(InputConstants.Key key, int glfwModifiers) {
        boolean mouse = key.getType() == InputConstants.Type.MOUSE;
        if (!mouse && key.getType() != InputConstants.Type.KEYSYM) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Hotkey(mouse ? Hotkey.Device.MOUSE : Hotkey.Device.KEYBOARD, key.getValue(),
                    (glfwModifiers & GLFW.GLFW_MOD_CONTROL) != 0, (glfwModifiers & GLFW.GLFW_MOD_ALT) != 0,
                    (glfwModifiers & GLFW.GLFW_MOD_SHIFT) != 0));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private static InputConstants.Key key(Hotkey hotkey) {
        return (hotkey.device() == Hotkey.Device.MOUSE ? InputConstants.Type.MOUSE : InputConstants.Type.KEYSYM)
                .getOrCreate(hotkey.code());
    }

    /** The hotkey as the player's keyboard layout names it. */
    public static Component name(Hotkey hotkey) {
        InputConstants.Key key = key(hotkey);
        Component name = key.getDisplayName();
        Component shift = hotkey.shift() ? KeyModifier.SHIFT.getCombinedName(key, () -> name) : name;
        Component alt = hotkey.alt() ? KeyModifier.ALT.getCombinedName(key, () -> shift) : shift;
        return hotkey.ctrl() ? KeyModifier.CONTROL.getCombinedName(key, () -> alt) : alt;
    }

    static boolean isDown(Hotkey hotkey) {
        return isDown(key(hotkey));
    }

    /** Whether the key is physically held, whatever its key mapping says. */
    static boolean isDown(InputConstants.Key key) {
        long window = Minecraft.getInstance().getWindow().getWindow();
        return switch (key.getType()) {
            case MOUSE -> GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
            case KEYSYM -> InputConstants.isKeyDown(window, key.getValue());
            case SCANCODE -> true; // GLFW cannot ask for scan codes; the release event has to do
        };
    }

    /** Every mapping that works in the game and could get in the way of a hotkey. */
    static List<HotkeyPolicy.Mapping> mappings() {
        Minecraft mc = Minecraft.getInstance();
        Options o = mc.options;
        Set<KeyMapping> reserved = Set.of(o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint,
                AnatomicaKeyMappings.RADIAL);
        boolean creative = mc.player != null && mc.player.isCreative();
        List<HotkeyPolicy.Mapping> out = new ArrayList<>();
        for (int code : HARD_CODED) {
            Hotkey key = Hotkey.key(code);
            out.add(new HotkeyPolicy.Mapping(name(key).getString(), key, true));
        }
        for (KeyMapping mapping : o.keyMappings) {
            boolean inGame = mapping.getKeyConflictContext().conflicts(KeyConflictContext.IN_GAME)
                    || KeyConflictContext.IN_GAME.conflicts(mapping.getKeyConflictContext());
            if (mapping.isUnbound() || !inGame
                    || (!creative && mapping.getCategory().equals(KeyMapping.CATEGORY_CREATIVE))) {
                continue;
            }
            int modifiers = switch (mapping.getKeyModifier()) {
                case CONTROL -> GLFW.GLFW_MOD_CONTROL;
                case SHIFT -> GLFW.GLFW_MOD_SHIFT;
                case ALT -> GLFW.GLFW_MOD_ALT;
                case NONE -> 0;
            };
            hotkey(mapping.getKey(), modifiers).ifPresent(key -> out.add(new HotkeyPolicy.Mapping(
                    Component.translatable(mapping.getName()).getString(), key, reserved.contains(mapping))));
        }
        return out;
    }

    /** Hides a held key from every key mapping until it is released. */
    static void swallow(InputConstants.Key key) {
        SWALLOWED.add(key);
        drain(key);
    }

    static void released(InputConstants.Key key) {
        SWALLOWED.remove(key);
    }

    /** Key repeats count as clicks too, so this runs for every event and every tick. */
    static void drainAll() {
        SWALLOWED.removeIf(key -> !isDown(key));
        SWALLOWED.forEach(ClientKeys::drain);
    }

    private static void drain(InputConstants.Key key) {
        for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            if (mapping.getKey().equals(key)) {
                while (mapping.consumeClick()) {
                    // only the count matters
                }
                mapping.setDown(false);
            }
        }
    }
}
