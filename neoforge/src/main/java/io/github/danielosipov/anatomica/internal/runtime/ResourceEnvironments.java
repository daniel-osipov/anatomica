package io.github.danielosipov.anatomica.internal.runtime;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceEnvironment;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.deficit.DeficitAccess;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;

/** The holder's side of resource math: free power (Spec 6.3) and the attributes resources add to their max (Spec 6). */
public final class ResourceEnvironments {
    private ResourceEnvironments() {}

    /** For every caller except the end of the holder's tick: stored attribute values stay. */
    public static ResourceEnvironment of(LivingEntity holder) {
        return of(holder, false);
    }

    /** For the end of the holder's tick, when equipment has applied its modifiers: stored values follow the current ones. */
    static ResourceEnvironment ticked(LivingEntity holder) {
        return of(holder, true);
    }

    private static ResourceEnvironment of(LivingEntity holder, boolean adoptAttributes) {
        Map<AnatomicaId, Double> attributes = new HashMap<>();
        for (ResourceDefinition def : RuntimeServiceImpl.pack().resources().values()) {
            def.maxAttribute().ifPresent(id -> attributes.put(id, value(holder, id)));
        }
        // Mobs pay for their power although their deficits are suspended too.
        boolean freePower = holder instanceof Player && DeficitAccess.suspended(holder);
        return new ResourceEnvironment(freePower, attributes, adoptAttributes);
    }

    /** The current value, or 0 if the attribute is not registered or the holder does not have it. */
    private static double value(LivingEntity holder, AnatomicaId id) {
        AttributeInstance instance = BuiltInRegistries.ATTRIBUTE.getHolder(IdConvert.toMc(id)).map(holder::getAttribute)
                .orElse(null);
        return instance == null ? 0.0 : instance.getValue();
    }
}
