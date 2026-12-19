package io.github.danielosipov.anatomica.api.mob;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.ApiStatus;

/**
 * Gives mobs a body and takes it away (Spec 4.1). Server-side and on the server thread only.
 *
 * <p>Only mobs in the entity type tag {@code anatomica:humanoid_mobs} can have a body. Most have none, and
 * {@link io.github.danielosipov.anatomica.api.AnatomicaApi#body} is empty for them. On a mob with a body, attribute
 * modifiers, effects, hooks, resources and upkeep work as on a player. Deficits, abilities and procedures do not, and a
 * toggle stays as it is.
 *
 * <p>Attribute modifiers are not saved with the mob but applied again when it loads. Health above the mob's natural
 * maximum is lost at that point.
 */
@ApiStatus.NonExtendable
public interface MobBodyService {

    /**
     * Returns whether {@code entity} can have a mob body.
     *
     * @param entity the entity
     * @return {@code true} for mobs in the tag {@code anatomica:humanoid_mobs}
     */
    boolean supports(Entity entity);

    /**
     * Gives {@code mob} a new body, replacing the one it has. Fires {@link MobBodyAssignEvent}. The {@code on_install}
     * hooks of the implants do not run. A mob at full health stays at full health.
     *
     * @param mob the mob
     * @param loadout the body
     * @return {@code false}, with the mob unchanged, if the event was canceled or nothing of the loadout fits
     * @throws IllegalArgumentException if the mob is not {@linkplain #supports supported}
     */
    boolean assign(Mob mob, MobLoadout loadout);

    /**
     * Picks one of the sets of a {@code mob_loadout} file and assigns it like {@link #assign}. The file's
     * {@code entities}, {@code chance} and {@code spawn_types} are ignored; the chances of single implants apply.
     *
     * @param mob the mob
     * @param loadoutId the ID of the loadout file
     * @return {@code false}, with the mob unchanged, if the picked set is empty, the event was canceled or nothing fits
     * @throws IllegalArgumentException if the loadout is unknown or the mob is not {@linkplain #supports supported}
     */
    boolean assignFrom(Mob mob, ResourceLocation loadoutId);

    /**
     * Removes the body of {@code mob} with everything it does. The implants are gone; nothing drops.
     *
     * @param mob the mob
     * @return whether the mob had a body
     */
    boolean clear(Mob mob);
}
