package io.github.danielosipov.anatomica.internal.deficit;

import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.deficit.DeficitProfile;
import io.github.danielosipov.anatomica.core.deficit.GraceTimers;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.death.DeathEvents;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import net.minecraft.server.level.ServerPlayer;

/**
 * Counts vital grace timers down for online, non-suspended players (Spec 9.7). Starting and stopping a timer syncs
 * the owner; plain countdown steps are written quietly, since the client counts down itself. At {@code 0} the holder
 * dies from {@code anatomica:vital_failure}, retried every tick until the death lands (spawn protection, Spike 11).
 */
public final class GraceTimerTicker {
    private GraceTimerTicker() {}

    public static void tick(ServerPlayer player) {
        BodyState state = player.getData(BodyAttachments.BODY);
        DeficitProfile profile = DeficitAccess.profile(player);
        if (state.graceTimers().isEmpty() && profile.lethal().isEmpty()) {
            return;
        }
        long grace = AnatomicaRuntime.body().serverDataPack().model(ModelSections.PROCEDURE).vitalGraceTicks();
        GraceTimers.Tick tick = GraceTimers.tick(state.graceTimers(), profile.lethal(), grace,
                DeficitAccess.suspended(player));
        BodyState next = state.withGraceTimers(tick.timers());
        if (tick.changed()) {
            AnatomicaRuntime.body().commitRuntime(player, next);
        } else if (!next.equals(state)) {
            player.setData(BodyAttachments.BODY, next);
        }
        if (!tick.expired().isEmpty()) {
            DeathEvents.kill(player, DeathEvents.VITAL_FAILURE);
        }
    }
}
