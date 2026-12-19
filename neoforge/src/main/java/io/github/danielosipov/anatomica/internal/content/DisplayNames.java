package io.github.danielosipov.anatomica.internal.content;

import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Translatable names of data-driven content; without a translation the ID is shown. */
public final class DisplayNames {
    private DisplayNames() {}

    /** An implant and its variant. */
    public static Component implant(ResourceLocation id, Optional<String> variant) {
        Component name = Component.translatableWithFallback(id.toLanguageKey("implant"), id.toString());
        return variant.<Component>map(v -> Component.translatableWithFallback("item.anatomica.implant.variant", "%s (%s)",
                name, Component.translatableWithFallback(id.toLanguageKey("implant") + ".variant." + v, v))).orElse(name);
    }

    /** An ability or zoom. */
    public static Component ability(ResourceLocation id) {
        return Component.translatableWithFallback(id.toLanguageKey("ability"), id.getPath());
    }

    public static Component resource(ResourceLocation id) {
        return Component.translatableWithFallback(id.toLanguageKey("resource"), id.getPath());
    }

    public static Component bodyPart(ResourceLocation id) {
        return Component.translatableWithFallback(id.toLanguageKey("body_part"), id.toString());
    }

    public static Component inactiveReason(ResourceLocation id) {
        return Component.translatableWithFallback(id.toLanguageKey("inactive_reason"), id.getPath());
    }
}
