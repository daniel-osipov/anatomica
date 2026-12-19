package io.github.danielosipov.anatomica.internal.body;

import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Which entities have a body (Spec 4.1): every player and corpse, and a mob once it was given one. A client only
 * learns what others can see, so there a mob has a body while it looks different from a natural one.
 *
 * <p>Never call {@code getData(BODY)} on a mob that may have none: that creates a body, and the mob keeps it.
 */
public final class BodyHolders {
    private static final BodyState NO_BODY = BodyState.empty();

    private BodyHolders() {}

    public static boolean hasBody(Entity entity) {
        return entity instanceof Player || entity instanceof CorpseEntity
                || entity instanceof Mob && (entity.level().isClientSide()
                        ? entity.hasData(BodyAttachments.CLIENT_APPEARANCE) : entity.hasData(BodyAttachments.BODY));
    }

    /** Whether effects run for {@code entity}: a server-side player or mob with a body. */
    public static boolean isActive(Entity entity) {
        return entity instanceof ServerPlayer
                || entity instanceof Mob && !entity.level().isClientSide() && entity.hasData(BodyAttachments.BODY);
    }

    /** The stored body; a natural one, which is not stored, for a mob without. */
    public static BodyState state(Entity holder) {
        return holder instanceof Mob ? holder.getExistingData(BodyAttachments.BODY).orElse(NO_BODY)
                : holder.getData(BodyAttachments.BODY);
    }
}
