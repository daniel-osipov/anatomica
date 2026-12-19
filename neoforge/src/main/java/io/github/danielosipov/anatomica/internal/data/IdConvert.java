package io.github.danielosipov.anatomica.internal.data;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import net.minecraft.resources.ResourceLocation;

/**
 * Conversion helpers between Minecraft or API types and their pure-Java counterparts.
 */
public final class IdConvert {
    private IdConvert() {}

    public static AnatomicaId toCore(ResourceLocation id) {
        return AnatomicaId.of(id.getNamespace(), id.getPath());
    }

    public static Hotkey toCore(io.github.danielosipov.anatomica.api.runtime.Hotkey key) {
        return new Hotkey(Hotkey.Device.valueOf(key.device().name()), key.code(), key.ctrl(), key.alt(), key.shift());
    }

    public static io.github.danielosipov.anatomica.api.runtime.Hotkey toApi(Hotkey key) {
        return new io.github.danielosipov.anatomica.api.runtime.Hotkey(
                io.github.danielosipov.anatomica.api.runtime.Hotkey.Device.valueOf(key.device().name()), key.code(),
                key.ctrl(), key.alt(), key.shift());
    }

    public static ResourceLocation toMc(AnatomicaId id) {
        return ResourceLocation.fromNamespaceAndPath(id.namespace(), id.path());
    }
}
