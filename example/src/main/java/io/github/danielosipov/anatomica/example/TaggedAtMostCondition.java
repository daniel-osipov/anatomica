package io.github.danielosipov.anatomica.example;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.api.condition.ConditionType;
import net.minecraft.resources.ResourceLocation;

/**
 * Example custom condition type: at most {@code max} active implants carry {@code tag}.
 */
final class TaggedAtMostCondition implements ConditionType {
    @Override
    public Condition parse(JsonObject json) {
        if (!json.has("tag") || !json.has("max")) {
            throw new IllegalArgumentException("tagged_at_most needs \"tag\" and \"max\"");
        }
        ResourceLocation tag = ResourceLocation.parse(json.get("tag").getAsString());
        int max = json.get("max").getAsInt();
        return context -> context.body().countImplantsWithTag(tag) <= max;
    }
}
