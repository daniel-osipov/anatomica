package io.github.danielosipov.anatomica.internal.runtime;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import io.github.danielosipov.anatomica.api.effect.EffectType;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.effect.EffectAction;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.minecraft.world.item.enchantment.effects.EnchantmentEntityEffect;
import net.minecraft.world.item.enchantment.effects.PlaySoundEffect;
import net.minecraft.world.item.enchantment.effects.SpawnParticlesEffect;

/**
 * {@code anatomica:play_sound} and {@code anatomica:spawn_particles} (Spec 8.2, Spike 14): the JSON shapes of Vanilla's
 * enchantment entity effects plus {@code target}, decoded with Vanilla's own codecs and run through
 * {@link EnchantmentEntityEffect#apply} with an empty item owned by the holder. Neither effect reads the item.
 */
public final class VanillaActions {
    private VanillaActions() {}

    /** The platform-parsed built-in actions, keyed by type ID. */
    public static Map<AnatomicaId, EffectTypeRegistry.ActionFactory> factories(
            HolderLookup.Provider registries) {
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registries);
        return Map.of(
                EffectTypeRegistry.PLAY_SOUND, (source, field, json) -> parse(ops, PlaySoundEffect.CODEC, source, field, json),
                EffectTypeRegistry.SPAWN_PARTICLES,
                (source, field, json) -> parse(ops, SpawnParticlesEffect.CODEC, source, field, json));
    }

    private static EffectType.Action parse(RegistryOps<JsonElement> ops, MapCodec<? extends EnchantmentEntityEffect> codec,
            String source, String field, JsonObject json) {
        EffectAction.Target target = target(source, field, json);
        EnchantmentEntityEffect effect = codec.codec().parse(ops, json)
                .getOrThrow(message -> new DataValidationException(source, field, message));
        return context -> ActionTargets.resolve(target, context).ifPresent(entity -> {
            if (entity.level() instanceof ServerLevel level) {
                effect.apply(level, context.level(),
                        new EnchantedItemInUse(ItemStack.EMPTY, null, context.holder(), item -> { }),
                        entity, entity.position());
            }
        });
    }

    private static EffectAction.Target target(String source, String field, JsonObject json) {
        JsonElement el = json.get("target");
        if (el == null || el.isJsonNull()) {
            return EffectAction.Target.SELF;
        }
        for (EffectAction.Target target : EffectAction.Target.values()) {
            if (el.isJsonPrimitive() && target.wireName().equals(el.getAsString())) {
                return target;
            }
        }
        throw new DataValidationException(source, field + ".target", "Unknown value '" + el + "'");
    }
}
