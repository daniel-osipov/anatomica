package io.github.danielosipov.anatomica.internal.runtime;

import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;

/** Matches the {@code "<id>"} and {@code "#<tag>"} entries of an effect's ID-or-tag list against a registry holder. */
public final class IdOrTag {
    private IdOrTag() {}

    public static <T> boolean matches(List<String> entries, Holder<T> holder, ResourceKey<? extends Registry<T>> registry) {
        for (String entry : entries) {
            boolean match = entry.startsWith("#")
                    ? holder.is(TagKey.create(registry, ResourceLocation.parse(entry.substring(1))))
                    : holder.is(ResourceLocation.parse(entry));
            if (match) {
                return true;
            }
        }
        return false;
    }
}
