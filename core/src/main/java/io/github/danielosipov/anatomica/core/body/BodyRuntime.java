package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Deep pure-Java orchestrator unifying body access, appearance resolution, anatomical mutation,
 * effect refresh, and split owner-vs-tracker synchronization across a two-adapter seam.
 *
 * <p>Evaluations are memoized per holder until its body or its side's data pack changes. Every refresh reports a
 * {@link BodyChange} against the previous refresh of the same owner on the same side; that baseline survives a new
 * entity of the owner (respawn) and lasts until {@link #forget}.
 *
 * <p>The server itself always uses the real appearance. What it sends to other players first goes through
 * {@link Concealment}, and it remembers the last version sent so that a concealment flipping on its own (a toggle, a
 * requirement) reaches them too.
 */
public final class BodyRuntime<H> {
    private record Memo(BodyState state, AnatomicaDataPack pack, EvaluatedBody evaluated) {}

    private record Observer(UUID ownerId, boolean clientSide) {}

    private final BodyRuntimePort<H> port;
    private final Map<H, Memo> memos = new WeakHashMap<>();
    /** Server only: the appearance every current watcher has. */
    private final Map<H, BodyAppearance> sent = new WeakHashMap<>();
    private final Map<Observer, EvaluatedBody> observed = new ConcurrentHashMap<>();
    private volatile AnatomicaDataPack serverData = AnatomicaDataPack.builtInDefault();
    private volatile AnatomicaDataPack clientData = AnatomicaDataPack.builtInDefault();

    public BodyRuntime(BodyRuntimePort<H> port) {
        this.port = Objects.requireNonNull(port, "port");
    }

    /**
     * Authority-aware anatomical snapshot for a holder.
     */
    public sealed interface ViewSnapshot {
        record Full(EvaluatedBody evaluated, BodyState state) implements ViewSnapshot {}

        record AppearanceOnly(UUID ownerId, BodyAppearance appearance) implements ViewSnapshot {}
    }

    public AnatomicaDataPack dataPack(boolean isClientSide) {
        return isClientSide ? clientData : serverData;
    }

    public AnatomicaDataPack serverDataPack() {
        return serverData;
    }

    public void setServerDataPack(AnatomicaDataPack data) {
        this.serverData = Objects.requireNonNull(data, "data");
    }

    public void setClientDataPack(AnatomicaDataPack data) {
        this.clientData = Objects.requireNonNull(data, "data");
    }

    public void resetClientDataPack() {
        this.clientData = AnatomicaDataPack.builtInDefault();
    }

    /** Evaluates the holder's body against its side's data pack, deficit rules included. */
    public EvaluatedBody evaluate(H holder) {
        Objects.requireNonNull(holder, "holder");
        return evaluate(holder, port.readBody(holder));
    }

    /** Drops the change baseline of {@code holder}'s owner on its side, e.g. when the owner logs out. */
    public void forget(H holder) {
        Objects.requireNonNull(holder, "holder");
        observed.remove(observer(holder));
        synchronized (memos) {
            memos.remove(holder);
        }
        synchronized (sent) {
            sent.remove(holder);
        }
    }

    private EvaluatedBody evaluate(H holder, BodyState state) {
        AnatomicaDataPack pack = dataPack(port.isClientSide(holder));
        synchronized (memos) {
            Memo memo = memos.get(holder);
            if (memo != null && memo.state() == state && memo.pack() == pack) {
                return memo.evaluated();
            }
        }
        EvaluatedBody evaluated = BodyEvaluator.evaluate(state, pack, port.ownerId(holder));
        synchronized (memos) {
            memos.put(holder, new Memo(state, pack, evaluated));
        }
        return evaluated;
    }

    private Observer observer(H holder) {
        return new Observer(port.ownerId(holder), port.isClientSide(holder));
    }

    private void refresh(H holder) {
        EvaluatedBody now = evaluate(holder);
        EvaluatedBody before = observed.put(observer(holder), now);
        port.refreshHolder(holder, before == null ? BodyChange.BASELINE : BodyChange.between(before, now));
    }

    public ViewSnapshot readView(H holder) {
        Objects.requireNonNull(holder, "holder");
        boolean client = port.isClientSide(holder);
        BodySchema schema = dataPack(client).schema();
        if (client && !port.isLocalPlayer(holder)) {
            Optional<BodyState> inspected = port.readInspectedBody(holder);
            if (inspected.isPresent()) {
                return new ViewSnapshot.Full(
                        BodyEvaluator.evaluate(inspected.get(), dataPack(true), port.ownerId(holder)), inspected.get());
            }
            BodyAppearance appearance = port.readClientAppearance(holder)
                    .orElseGet(() -> BodyAppearance.naturalDefault(schema));
            return new ViewSnapshot.AppearanceOnly(port.ownerId(holder), appearance);
        }
        return new ViewSnapshot.Full(evaluate(holder), port.readBody(holder));
    }

    public BodyAppearance resolveAppearance(H holder) {
        return switch (readView(holder)) {
            case ViewSnapshot.Full full -> full.evaluated().appearance();
            case ViewSnapshot.AppearanceOnly app -> app.appearance();
        };
    }

    /**
     * Replaces the holder's body with a committed procedure result, reconciles effects, and broadcasts
     * split sync on the server.
     */
    public void commitBody(H holder, BodyState updated) {
        Objects.requireNonNull(holder, "holder");
        Objects.requireNonNull(updated, "updated");
        port.writeBody(holder, updated);
        refresh(holder);
        if (!port.isClientSide(holder)) {
            // A listener of the refresh may have committed again, so the holder's current body is sent.
            syncAll(holder, port.readBody(holder));
        }
    }

    /**
     * Commits runtime changes (resources, disable, cooldowns, bindings). Only the owner is synced, unless the change
     * altered the public appearance (disabling a locomotion replacement can make the holder legless).
     */
    public void commitRuntime(H holder, BodyState updated) {
        Objects.requireNonNull(holder, "holder");
        Objects.requireNonNull(updated, "updated");
        boolean client = port.isClientSide(holder);
        BodyAppearance before = client ? null : lastSent(holder).orElseGet(() -> publicAppearance(holder));
        port.writeBody(holder, updated);
        refresh(holder);
        if (!client) {
            if (before.equals(publicAppearance(holder))) {
                port.sendOwnerBody(holder, port.readBody(holder));
            } else {
                syncAll(holder, port.readBody(holder));
            }
        }
    }

    public void refreshAndSyncOwner(H holder) {
        Objects.requireNonNull(holder, "holder");
        refresh(holder);
        port.sendOwnerBody(holder, port.readBody(holder));
    }

    public void refreshAndSyncAll(H holder) {
        Objects.requireNonNull(holder, "holder");
        refresh(holder);
        syncAll(holder, port.readBody(holder));
    }

    private void syncAll(H holder, BodyState state) {
        port.sendOwnerBody(holder, state);
        sendToTrackers(holder, publicAppearance(holder));
    }

    /** Server only: the appearance other players may see (Spec 11.6). */
    private BodyAppearance publicAppearance(H holder) {
        return Concealment.apply(evaluate(holder).appearance(), port.concealments(holder), serverData);
    }

    private Optional<BodyAppearance> lastSent(H holder) {
        synchronized (sent) {
            return Optional.ofNullable(sent.get(holder));
        }
    }

    private void sendToTrackers(H holder, BodyAppearance appearance) {
        remember(holder, appearance);
        port.sendAppearanceToTrackers(holder, appearance);
    }

    private void remember(H holder, BodyAppearance appearance) {
        synchronized (sent) {
            // A respawned entity equals its predecessor; removing first makes the new one the weak key.
            sent.remove(holder);
            sent.put(holder, appearance);
        }
    }

    /**
     * Server only: sends the appearance to other players if it differs from the last one they got. Needed where a
     * concealment changes without a body commit.
     */
    public void syncAppearanceIfChanged(H holder) {
        Objects.requireNonNull(holder, "holder");
        BodyAppearance now = publicAppearance(holder);
        if (lastSent(holder).filter(now::equals).isEmpty()) {
            sendToTrackers(holder, now);
        }
    }

    public void onStartTracking(H watcher, H target) {
        Objects.requireNonNull(watcher, "watcher");
        Objects.requireNonNull(target, "target");
        BodyAppearance now = publicAppearance(target);
        if (lastSent(target).filter(before -> !before.equals(now)).isPresent()) {
            sendToTrackers(target, now);
        } else {
            remember(target, now);
        }
        port.sendAppearanceToWatcher(watcher, target, now);
    }

    public void onClientReceiveDatapack(AnatomicaDataPack data, H localPlayerOrNull) {
        setClientDataPack(data);
        if (localPlayerOrNull != null) {
            port.refreshDimensionsOnly(localPlayerOrNull);
        }
    }

    public void onClientReceiveOwnerBody(H holder, BodyState state) {
        Objects.requireNonNull(holder, "holder");
        Objects.requireNonNull(state, "state");
        if (!port.isLocalPlayer(holder)) {
            return;
        }
        port.writeBody(holder, state);
        port.writeClientAppearance(holder, Optional.empty());
        port.refreshDimensionsOnly(holder);
    }

    public void onClientReceiveRemoteAppearance(H holder, BodyAppearance appearance) {
        Objects.requireNonNull(holder, "holder");
        Objects.requireNonNull(appearance, "appearance");
        if (port.isLocalPlayer(holder)) {
            return;
        }
        port.writeClientAppearance(holder, Optional.of(appearance));
        port.refreshDimensionsOnly(holder);
    }
}
