package io.github.danielosipov.anatomica.internal.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/**
 * The radial menu key. Anatomica has none for abilities: their hotkeys belong to the implants and are assigned in the
 * menu, and mods may register keys of their own (Spec 8.3).
 */
public final class AnatomicaKeyMappings {
    public static final KeyMapping RADIAL = new KeyMapping("key.anatomica.radial_menu", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R, "key.categories.anatomica");

    private AnatomicaKeyMappings() {}

    public static void onRegister(RegisterKeyMappingsEvent event) {
        event.register(RADIAL);
    }
}
