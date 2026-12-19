package io.github.danielosipov.anatomica.example;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.api.effect.EffectType;
import net.minecraft.world.entity.LivingEntity;

/**
 * Example custom effect action ({@code anatomica_example:leap}): launches the holder along their look direction.
 * {@code strength} comes from the implant JSON, so tuning stays in the datapack.
 */
final class LeapEffectType implements EffectType {
    @Override
    public Action parse(JsonObject params) {
        if (!params.has("strength") || !params.get("strength").isJsonPrimitive()) {
            throw new IllegalArgumentException("leap needs a numeric \"strength\"");
        }
        double strength = params.get("strength").getAsDouble();
        if (!(strength > 0.0) || Double.isInfinite(strength)) {
            throw new IllegalArgumentException("leap \"strength\" must be > 0, was " + strength);
        }
        return context -> {
            LivingEntity holder = context.holder();
            holder.setDeltaMovement(holder.getDeltaMovement().add(holder.getLookAngle().scale(strength)));
            holder.hurtMarked = true;
            holder.resetFallDistance();
        };
    }
}
