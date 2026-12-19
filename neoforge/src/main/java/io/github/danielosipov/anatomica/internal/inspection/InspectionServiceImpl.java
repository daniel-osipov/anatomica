package io.github.danielosipov.anatomica.internal.inspection;

import io.github.danielosipov.anatomica.api.inspection.BodyInspection;
import io.github.danielosipov.anatomica.api.inspection.InspectionService;
import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.core.body.BodyRuntime;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import io.github.danielosipov.anatomica.internal.inspection.InspectionPayloads.SyncInspected;
import io.github.danielosipov.anatomica.internal.network.AnatomicaNetwork;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Server-side inspections (Spec 13). Sessions are keyed by viewer UUID and target entity ID; the full body goes to
 * the viewer on open, on every body sync of the target, and an empty state on close.
 */
public final class InspectionServiceImpl implements InspectionService {
    public static final InspectionServiceImpl INSTANCE = new InspectionServiceImpl(
            AnatomicaNetwork::sendIfSupported, InspectionServiceImpl::isTracking);

    private final BiConsumer<ServerPlayer, SyncInspected> sender;
    private final BiPredicate<ServerPlayer, Entity> tracking;
    private final Map<Key, Session> sessions = new LinkedHashMap<>();

    private record Key(UUID viewer, int target) {}

    /**
     * @param sender delivers a payload to a viewer (production: only if its client has the channel)
     * @param tracking whether a viewer currently tracks a target
     */
    public InspectionServiceImpl(BiConsumer<ServerPlayer, SyncInspected> sender, BiPredicate<ServerPlayer, Entity> tracking) {
        this.sender = Objects.requireNonNull(sender, "sender");
        this.tracking = Objects.requireNonNull(tracking, "tracking");
    }

    /**
     * Whether the viewer is paired with the target entity. A visible chunk is not enough: spectators and entities
     * beyond their tracking range are never paired, so no StopTracking would ever close the session.
     */
    private static boolean isTracking(ServerPlayer viewer, Entity target) {
        return target.level().getChunkSource() instanceof ServerChunkCache chunks
                && chunks.chunkMap.getPlayersWatching(target).contains(viewer);
    }

    @Override
    public BodyInspection open(ServerPlayer viewer, Entity target) {
        Objects.requireNonNull(viewer, "viewer");
        Objects.requireNonNull(target, "target");
        if (!(target instanceof Player) && !(target instanceof CorpseEntity)) {
            throw new IllegalArgumentException("Only players and corpses have a body: " + target);
        }
        if (target == viewer || target.getUUID().equals(viewer.getUUID())) {
            throw new IllegalArgumentException("A player always has its own full body; inspect someone else");
        }
        if (target.level() != viewer.level() || target.isRemoved() || !tracking.test(viewer, target)) {
            throw new IllegalArgumentException("The viewer does not track " + target);
        }
        Session session = sessions.computeIfAbsent(new Key(viewer.getUUID(), target.getId()),
                key -> new Session(viewer, target));
        session.sync();
        return session;
    }

    @Override
    public Optional<BodyInspection> find(ServerPlayer viewer, Entity target) {
        return Optional.ofNullable(sessions.get(new Key(viewer.getUUID(), target.getId())));
    }

    /** Called whenever the target's full body is synced (any committed change). */
    public void onBodySynced(Entity target, BodyState state) {
        for (Session session : List.copyOf(sessions.values())) {
            if (session.target.getId() == target.getId()) {
                session.send(state);
            }
        }
    }

    public void onStopTracking(ServerPlayer viewer, Entity target) {
        close(new Key(viewer.getUUID(), target.getId()), true);
    }

    /** The viewer left or became a new entity (respawn): every inspection it had ends. */
    public void onViewerGone(ServerPlayer viewer) {
        for (Key key : List.copyOf(sessions.keySet())) {
            if (key.viewer().equals(viewer.getUUID())) {
                // Sent to the current entity: after a respawn the session still holds the old one.
                close(key, true, viewer);
            }
        }
    }

    /** The viewer's client released the inspection itself; nothing needs to be sent back. */
    public void onReleased(ServerPlayer viewer, int targetEntityId) {
        close(new Key(viewer.getUUID(), targetEntityId), false);
    }

    private void close(Key key, boolean notify) {
        Session session = sessions.get(key);
        if (session != null) {
            close(key, notify, session.viewer);
        }
    }

    private void close(Key key, boolean notify, ServerPlayer recipient) {
        Session session = sessions.remove(key);
        if (session == null) {
            return;
        }
        session.open = false;
        if (notify) {
            sender.accept(recipient, SyncInspected.closed(key.target()));
        }
    }

    private final class Session implements BodyInspection {
        private final ServerPlayer viewer;
        private final Entity target;
        private List<ValidationMessage> messages = List.of();
        private boolean open = true;

        Session(ServerPlayer viewer, Entity target) {
            this.viewer = viewer;
            this.target = target;
        }

        void sync() {
            // Server side, so the view is always the full stored body.
            if (AnatomicaRuntime.body().readView(target) instanceof BodyRuntime.ViewSnapshot.Full full) {
                send(full.state());
            }
        }

        void send(BodyState state) {
            sender.accept(viewer, new SyncInspected(target.getId(), Optional.of(state), messages));
        }

        @Override
        public ServerPlayer viewer() {
            return viewer;
        }

        @Override
        public Entity target() {
            return target;
        }

        @Override
        public boolean isOpen() {
            return open;
        }

        @Override
        public void showValidation(ValidationResult result) {
            Objects.requireNonNull(result, "result");
            if (!open) {
                return;
            }
            messages = result.messages();
            sync();
        }

        @Override
        public void close() {
            InspectionServiceImpl.this.close(new Key(viewer.getUUID(), target.getId()), true);
        }
    }
}
