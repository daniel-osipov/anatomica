package io.github.danielosipov.anatomica.internal.deficit;

import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.deficit.DeficitProfile;
import io.github.danielosipov.anatomica.core.view.SightCover;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Deficit profile per player, derived from {@code BodyRuntime}'s memoized evaluation (recomputed only when the body or
 * data pack changes); every per-tick deficit handler reads it from here. Remote players on a client hold no body, so
 * their profile is empty.
 */
public final class DeficitAccess {
    private DeficitAccess() {}

    /** The deficit consequences of {@code player}'s body, whether or not they are suspended. */
    public static DeficitProfile profile(Player player) {
        return DeficitProfile.of(AnatomicaRuntime.body().dataPack(player.level().isClientSide()).deficits(),
                AnatomicaRuntime.body().evaluate(player));
    }

    /** The consequences to enforce now: none while {@link #suspended}. */
    public static DeficitProfile enforced(LivingEntity holder) {
        return holder instanceof Player player && !suspended(holder) ? profile(player) : DeficitProfile.NONE;
    }

    /** What {@code player} cannot see: covers, except as a spectator, and lost sight if it is enforced (Spec 9.10). */
    public static SightCover sight(Player player) {
        if (player.isSpectator()) {
            return SightCover.NONE;
        }
        AnatomicaDataPack pack = AnatomicaRuntime.body().dataPack(player.level().isClientSide());
        return SightCover.of(pack, player.getData(BodyAttachments.BODY).implants(), AnatomicaRuntime.body().evaluate(player))
                .withLost(enforced(player).sightLoss(), pack.model(ModelSections.SIGHT));
    }

    /** Whether deficits do nothing: in Creative and Spectator (Spec 9.7), and always on mobs (Spec 4.1). */
    public static boolean suspended(LivingEntity holder) {
        return !(holder instanceof Player player) || player.isCreative() || player.isSpectator();
    }
}
