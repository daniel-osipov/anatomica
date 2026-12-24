package io.github.danielosipov.anatomica.core.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyRuntime.ViewSnapshot;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BodyRuntimeTest {

    private static final class FakeHolder {
        final UUID id;
        final boolean clientSide;
        final boolean localPlayer;
        BodyState body = BodyState.empty();
        Optional<BodyAppearance> clientAppearance = Optional.empty();
        Optional<BodyState> inspected = Optional.empty();
        int refreshCount;
        final List<BodyChange> changes = new ArrayList<>();
        int dimensionRefreshCount;
        List<EffectBlock.Conceal> conceals = List.of();

        FakeHolder(UUID id, boolean clientSide, boolean localPlayer) {
            this.id = id;
            this.clientSide = clientSide;
            this.localPlayer = localPlayer;
        }
    }

    private static final class InMemoryBodyPort implements BodyRuntimePort<FakeHolder> {
        final List<BodyState> ownerPackets = new ArrayList<>();
        final List<BodyAppearance> trackerAppearances = new ArrayList<>();
        final List<BodyAppearance> watcherAppearances = new ArrayList<>();
        /** Runs once inside the next refresh, like a listener of a function or deficit event. */
        Runnable onRefresh = () -> { };

        @Override
        public UUID ownerId(FakeHolder holder) {
            return holder.id;
        }

        @Override
        public boolean isClientSide(FakeHolder holder) {
            return holder.clientSide;
        }

        @Override
        public boolean isLocalPlayer(FakeHolder holder) {
            return holder.localPlayer;
        }

        @Override
        public BodyState readBody(FakeHolder holder) {
            return holder.body;
        }

        @Override
        public void writeBody(FakeHolder holder, BodyState state) {
            holder.body = state;
        }

        @Override
        public Optional<BodyAppearance> readClientAppearance(FakeHolder holder) {
            return holder.clientAppearance;
        }

        @Override
        public void writeClientAppearance(FakeHolder holder, Optional<BodyAppearance> appearance) {
            holder.clientAppearance = appearance;
        }

        @Override
        public Optional<BodyState> readInspectedBody(FakeHolder holder) {
            return holder.inspected;
        }

        @Override
        public void refreshHolder(FakeHolder holder, BodyChange change) {
            holder.refreshCount++;
            holder.changes.add(change);
            Runnable listener = onRefresh;
            onRefresh = () -> { };
            listener.run();
        }

        @Override
        public List<EffectBlock.Conceal> concealments(FakeHolder holder) {
            return holder.conceals;
        }

        @Override
        public void refreshDimensionsOnly(FakeHolder holder) {
            holder.dimensionRefreshCount++;
        }

        @Override
        public void sendOwnerBody(FakeHolder holder, BodyState state) {
            ownerPackets.add(state);
        }

        @Override
        public void sendAppearanceToTrackers(FakeHolder holder, BodyAppearance appearance) {
            trackerAppearances.add(appearance);
        }

        @Override
        public void sendAppearanceToWatcher(FakeHolder watcher, FakeHolder target, BodyAppearance appearance) {
            watcherAppearances.add(appearance);
        }
    }

    @Test
    void clientViewOfARemoteHolderIsFullOnlyWhileAnInspectedBodyIsPresent() {
        InMemoryBodyPort port = new InMemoryBodyPort();
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(port);
        FakeHolder remote = new FakeHolder(UUID.randomUUID(), true, false);
        assertTrue(runtime.readView(remote) instanceof ViewSnapshot.AppearanceOnly);

        BodyState inspected = BodyState.empty()
                .withPartState(runtime.serverDataPack().schema(), CoreIds.HEART, CorePartState.MISSING);
        remote.inspected = Optional.of(inspected);
        ViewSnapshot.Full full = assertInstanceOf(ViewSnapshot.Full.class, runtime.readView(remote));
        assertEquals(inspected, full.state());
        assertFalse(full.evaluated().functions().contains(CoreIds.CIRCULATION));
        assertEquals(BodyState.empty(), remote.body, "the inspected copy never replaces the holder's own attachment");

        remote.inspected = Optional.empty();
        assertTrue(runtime.readView(remote) instanceof ViewSnapshot.AppearanceOnly);
    }

    @Test
    void commitBodyBroadcastsSplitSyncPerCommit() {
        InMemoryBodyPort port = new InMemoryBodyPort();
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(port);
        FakeHolder serverPlayer = new FakeHolder(UUID.randomUUID(), false, false);
        BodySchema schema = runtime.serverDataPack().schema();
        BodyState noHeart = BodyState.empty().withPartState(schema, CoreIds.HEART, CorePartState.MISSING);

        runtime.commitBody(serverPlayer, noHeart);
        runtime.commitBody(serverPlayer, noHeart.withPartState(schema, CoreIds.LEFT_ARM, CorePartState.MISSING));

        assertEquals(2, serverPlayer.refreshCount);
        assertEquals(2, port.ownerPackets.size());
        assertEquals(2, port.trackerAppearances.size());

        // Tracker appearance excludes internal organ (heart) and exposes missing limb (left_arm)
        BodyAppearance lastTracker = port.trackerAppearances.getLast();
        assertTrue(lastTracker.isPartMissing(CoreIds.LEFT_ARM));
        assertFalse(lastTracker.visibleParts().containsKey(CoreIds.HEART));
    }

    @Test
    void commitBodyWritesRefreshesAndBroadcastsOnServerOnly() {
        InMemoryBodyPort port = new InMemoryBodyPort();
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(port);
        FakeHolder serverPlayer = new FakeHolder(UUID.randomUUID(), false, false);
        BodyState committed = BodyState.empty()
                .withPartState(runtime.serverDataPack().schema(), CoreIds.RIGHT_ARM, CorePartState.MISSING);

        runtime.commitBody(serverPlayer, committed);

        assertEquals(committed, serverPlayer.body);
        assertEquals(1, serverPlayer.refreshCount);
        assertEquals(List.of(committed), port.ownerPackets);
        assertTrue(port.trackerAppearances.getFirst().isPartMissing(CoreIds.RIGHT_ARM));

        FakeHolder clientPlayer = new FakeHolder(UUID.randomUUID(), true, true);
        runtime.commitBody(clientPlayer, committed);
        assertEquals(1, port.ownerPackets.size(), "Clients never broadcast");
    }

    @Test
    void commitRuntimeRefreshesAndSyncsOnlyTheOwner() {
        InMemoryBodyPort port = new InMemoryBodyPort();
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(port);
        FakeHolder serverPlayer = new FakeHolder(UUID.randomUUID(), false, false);
        BodyState updated = BodyState.empty().withResources(java.util.Map.of(CoreIds.id("energy"),
                new PoolResourceRecord(3.0, 10L)));

        runtime.commitRuntime(serverPlayer, updated);

        assertEquals(updated, serverPlayer.body);
        assertEquals(1, serverPlayer.refreshCount);
        assertEquals(List.of(updated), port.ownerPackets);
        assertTrue(port.trackerAppearances.isEmpty(), "runtime values are private to the owner");
    }

    @Test
    void commitRuntimeSyncsTrackersWhenDisablingFlipsTheAppearance() {
        InMemoryBodyPort port = new InMemoryBodyPort();
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(port);
        runtime.setServerDataPack(io.github.danielosipov.anatomica.core.TestFixtures.pack());
        FakeHolder serverPlayer = new FakeHolder(UUID.randomUUID(), false, false);
        UUID legId = UUID.randomUUID();
        BodyState schemaBody = BodyState.empty().withPartState(runtime.serverDataPack().schema(),
                CoreIds.RIGHT_LEG, CorePartState.MISSING);
        java.util.Map<AnatomicaId, PartRecord> parts = new java.util.LinkedHashMap<>(schemaBody.parts());
        parts.put(CoreIds.LEFT_LEG, new PartRecord(CorePartState.REPLACED, OriginRecord.SELF, Optional.of(legId), Map.of()));
        ImplantInstanceRecord leg = new ImplantInstanceRecord(legId, io.github.danielosipov.anatomica.core.TestFixtures.CYBER_LEG,
                ImplantKind.REPLACEMENT,
                new io.github.danielosipov.anatomica.core.implant.SlotAddress.PartTarget(CoreIds.LEFT_LEG).toString(),
                Optional.empty(), 0L, 0L, 0L, 0.0, Map.of());
        BodyState walking = new BodyState(BodyState.FORMAT_VERSION, parts, Map.of(), Map.of(legId, leg),
                0L, 0L, Map.of(), Map.of());
        serverPlayer.body = walking;
        assertFalse(runtime.resolveAppearance(serverPlayer).legless(), "precondition: the cyber leg walks");

        runtime.commitRuntime(serverPlayer, walking.withResources(Map.of()));
        assertTrue(port.trackerAppearances.isEmpty(), "an unchanged appearance stays private");

        runtime.commitRuntime(serverPlayer,
                io.github.danielosipov.anatomica.core.runtime.InactiveMath.disable(walking, legId, 0L, 100L));

        assertEquals(1, port.trackerAppearances.size(), "trackers must learn the holder became legless");
        assertTrue(port.trackerAppearances.get(0).legless());
    }

    @Test
    void commitRuntimeSyncsTrackersWhenAVisibleImplantIsDisabled() {
        InMemoryBodyPort port = new InMemoryBodyPort();
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(port);
        runtime.setServerDataPack(io.github.danielosipov.anatomica.core.TestFixtures.pack());
        FakeHolder serverPlayer = new FakeHolder(UUID.randomUUID(), false, false);
        UUID heartId = UUID.randomUUID();
        UUID batteryId = UUID.randomUUID();
        ImplantInstanceRecord heart = new ImplantInstanceRecord(heartId,
                io.github.danielosipov.anatomica.core.TestFixtures.SECONDARY_HEART, ImplantKind.EXTENSION,
                new io.github.danielosipov.anatomica.core.implant.SlotAddress.PartSlot(CoreIds.TORSO, "a").toString(),
                Optional.empty(), 0L, 0L, 0L, 0.0, Map.of());
        ImplantInstanceRecord battery = new ImplantInstanceRecord(batteryId,
                io.github.danielosipov.anatomica.core.TestFixtures.BATTERY, ImplantKind.EXTENSION,
                new io.github.danielosipov.anatomica.core.implant.SlotAddress.PartSlot(CoreIds.TORSO, "b").toString(),
                Optional.empty(), 0L, 0L, 0L, 0.0, Map.of());
        BodyState body = new BodyState(BodyState.FORMAT_VERSION, Map.of(), Map.of(),
                Map.of(heartId, heart, batteryId, battery), 0L, 0L, Map.of(), Map.of());
        serverPlayer.body = body;

        runtime.commitRuntime(serverPlayer,
                io.github.danielosipov.anatomica.core.runtime.InactiveMath.disable(body, batteryId, 0L, 100L));
        assertTrue(port.trackerAppearances.isEmpty(), "disabling an implant without a visual stays private");

        runtime.commitRuntime(serverPlayer,
                io.github.danielosipov.anatomica.core.runtime.InactiveMath.disable(serverPlayer.body, heartId, 0L, 100L));
        assertEquals(1, port.trackerAppearances.size(), "trackers must learn the visible implant switched off");
        assertTrue(port.trackerAppearances.get(0).visibleImplants().get(0).inactive());
    }

    @Test
    void remoteClientUsesAppearanceProjectionAndIgnoresOwnerPackets() {
        InMemoryBodyPort port = new InMemoryBodyPort();
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(port);
        UUID ownerId = UUID.randomUUID();
        FakeHolder localClient = new FakeHolder(ownerId, true, true);
        FakeHolder remoteClient = new FakeHolder(UUID.randomUUID(), true, false);

        // Unpopulated remote client defaults to natural public appearance-only snapshot
        ViewSnapshot initialRemote = runtime.readView(remoteClient);
        var remoteView = assertInstanceOf(ViewSnapshot.AppearanceOnly.class, initialRemote);
        assertFalse(remoteView.appearance().isPartMissing(CoreIds.LEFT_ARM));

        // Receiving owner body for remote entity is ignored; local player applies it + clears cached appearance
        BodyState mutated = BodyState.empty().withPartState(runtime.serverDataPack().schema(), CoreIds.LEFT_ARM, CorePartState.MISSING);
        runtime.onClientReceiveOwnerBody(remoteClient, mutated);
        assertEquals(BodyState.empty(), remoteClient.body);
        assertEquals(0, remoteClient.dimensionRefreshCount);

        remoteClient.clientAppearance = Optional.of(BodyAppearance.naturalDefault(runtime.serverDataPack().schema()));
        localClient.clientAppearance = Optional.of(BodyAppearance.naturalDefault(runtime.serverDataPack().schema()));
        runtime.onClientReceiveOwnerBody(localClient, mutated);
        assertEquals(mutated, localClient.body);
        assertTrue(localClient.clientAppearance.isEmpty());
        assertEquals(1, localClient.dimensionRefreshCount);
        var localView = assertInstanceOf(ViewSnapshot.Full.class, runtime.readView(localClient));
        assertTrue(localView.evaluated().appearance().isPartMissing(CoreIds.LEFT_ARM));

        // Receiving remote appearance updates remote client only, ignores local player
        BodyAppearance missingLeg = new BodyAppearance(Map.of(), true);
        runtime.onClientReceiveRemoteAppearance(localClient, missingLeg);
        assertTrue(localClient.clientAppearance.isEmpty());

        runtime.onClientReceiveRemoteAppearance(remoteClient, missingLeg);
        assertTrue(runtime.resolveAppearance(remoteClient).legless());
        assertEquals(1, remoteClient.dimensionRefreshCount);
    }

    @Test
    void lifecycleAndDeathCloneHooksPreserveSpecSemantics() {
        InMemoryBodyPort port = new InMemoryBodyPort();
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(port);
        FakeHolder original = new FakeHolder(UUID.randomUUID(), false, false);
        FakeHolder respawned = new FakeHolder(original.id, false, false);
        FakeHolder watcher = new FakeHolder(UUID.randomUUID(), false, false);

        AnatomicaId pathMarker = AnatomicaId.parse("spacemarine:astartes_path");
        original.body = new BodyState(
                BodyState.FORMAT_VERSION,
                Map.of(
                        CoreIds.LEFT_EYE, new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), Map.of(CoreIds.PERMANENT_MARKER, "")),
                        CoreIds.RIGHT_ARM, new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), Map.of())
                ),
                Map.of(pathMarker, "1"),
                Map.of(),
                0L, 0L, Map.of(), Map.of()
        );

        runtime.onStartTracking(watcher, original);
        assertEquals(1, port.watcherAppearances.size());
        assertTrue(port.watcherAppearances.getFirst().isPartMissing(CoreIds.RIGHT_ARM));
        assertFalse(port.watcherAppearances.getFirst().visibleParts().containsKey(CoreIds.LEFT_EYE));

        respawned.body = io.github.danielosipov.anatomica.core.death.DeathRouter.route(original.body,
                AnatomicaDataPack.builtInDefault(), Map.of(), false, false, false, UUID.randomUUID(), BodyClock.fixed(0L, 0L)).respawnBody();
        assertTrue(respawned.body.markers().containsKey(pathMarker));
        assertEquals(CorePartState.MISSING, respawned.body.parts().get(CoreIds.LEFT_EYE).state());
        assertFalse(respawned.body.parts().containsKey(CoreIds.RIGHT_ARM));

        runtime.refreshAndSyncOwner(respawned);
        assertEquals(1, respawned.refreshCount);
        assertEquals(1, port.ownerPackets.size());
        assertEquals(0, port.trackerAppearances.size());

        runtime.refreshAndSyncAll(respawned);
        assertEquals(2, respawned.refreshCount);
        assertEquals(2, port.ownerPackets.size());
        assertEquals(1, port.trackerAppearances.size());

        AnatomicaDataPack customPack = AnatomicaDataPack.builtInDefault();
        runtime.onClientReceiveDatapack(customPack, original);
        assertEquals(1, original.dimensionRefreshCount);
    }

    private static final AnatomicaId LEFT_HAND_MISSING = AnatomicaId.of("anatomica", "left_hand_missing");

    @Test
    void evaluateIsMemoizedUntilTheBodyOrDataPackChanges() {
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(new InMemoryBodyPort());
        FakeHolder holder = new FakeHolder(UUID.randomUUID(), false, false);

        EvaluatedBody first = runtime.evaluate(holder);
        assertSame(first, runtime.evaluate(holder), "Same body and pack: no re-evaluation");

        holder.body = BodyState.empty().withPartState(runtime.serverDataPack().schema(), CoreIds.LEFT_ARM,
                CorePartState.MISSING);
        EvaluatedBody second = runtime.evaluate(holder);
        assertNotSame(first, second, "A new body is evaluated again");

        AnatomicaDataPack p = runtime.serverDataPack();
        runtime.setServerDataPack(p.with(DatapackSections.IMPLANTS, p.implants()));
        assertNotSame(second, runtime.evaluate(holder), "A new data pack is evaluated again");
    }

    @Test
    void refreshReportsFunctionAndDeficitChangesSinceTheLastRefresh() {
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(new InMemoryBodyPort());
        FakeHolder holder = new FakeHolder(UUID.randomUUID(), false, false);
        BodyState noLeftArm = BodyState.empty().withPartState(runtime.serverDataPack().schema(), CoreIds.LEFT_ARM,
                CorePartState.MISSING);

        runtime.refreshAndSyncOwner(holder);
        assertTrue(holder.changes.getLast().isBaseline(), "The first refresh only records a baseline");
        assertTrue(holder.changes.getLast().isEmpty());

        runtime.commitBody(holder, noLeftArm);
        BodyChange lost = holder.changes.getLast();
        assertFalse(lost.isBaseline());
        assertTrue(lost.lostFunctions().contains(CoreIds.LEFT_HAND), "Lost: " + lost.lostFunctions());
        assertEquals(Set.of(), lost.gainedFunctions());
        assertEquals(Set.of(LEFT_HAND_MISSING), lost.activatedDeficits());
        assertEquals(Set.of(), lost.deactivatedDeficits());

        runtime.commitRuntime(holder, noLeftArm);
        assertTrue(holder.changes.getLast().isEmpty(), "No anatomical change, nothing to report");

        runtime.commitBody(holder, BodyState.empty());
        BodyChange regained = holder.changes.getLast();
        assertTrue(regained.gainedFunctions().contains(CoreIds.LEFT_HAND));
        assertEquals(Set.of(LEFT_HAND_MISSING), regained.deactivatedDeficits());
    }

    @Test
    void baselinesAreKeptPerSideAndForgetRestartsThem() {
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(new InMemoryBodyPort());
        UUID owner = UUID.randomUUID();
        FakeHolder server = new FakeHolder(owner, false, false);
        FakeHolder client = new FakeHolder(owner, true, true);
        BodyState noLeftArm = BodyState.empty().withPartState(runtime.serverDataPack().schema(), CoreIds.LEFT_ARM,
                CorePartState.MISSING);

        runtime.refreshAndSyncOwner(server);
        runtime.commitBody(client, noLeftArm);
        assertTrue(client.changes.getLast().isBaseline(), "The client side has its own baseline");

        FakeHolder respawned = new FakeHolder(owner, false, false);
        runtime.commitBody(respawned, noLeftArm);
        assertTrue(respawned.changes.getLast().lostFunctions().contains(CoreIds.LEFT_HAND),
                "A new entity of the same owner continues the owner's baseline");

        runtime.forget(respawned);
        runtime.refreshAndSyncOwner(respawned);
        assertTrue(respawned.changes.getLast().isBaseline(), "forget drops the baseline");
    }

    private static final EffectBlock.Conceal HIDE_STUMP = new EffectBlock.Conceal(List.of(), Set.of(CoreIds.LEFT_ARM),
            EffectBlock.ShowAs.NATURAL);

    @Test
    void othersGetTheConcealedAppearanceWhileTheServerKeepsTheRealOne() {
        InMemoryBodyPort port = new InMemoryBodyPort();
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(port);
        FakeHolder player = new FakeHolder(UUID.randomUUID(), false, false);
        player.conceals = List.of(HIDE_STUMP);
        BodyState noLeftArm = BodyState.empty().withPartState(runtime.serverDataPack().schema(), CoreIds.LEFT_ARM,
                CorePartState.MISSING);

        runtime.commitBody(player, noLeftArm);
        runtime.onStartTracking(new FakeHolder(UUID.randomUUID(), false, false), player);

        assertFalse(port.trackerAppearances.getLast().isPartMissing(CoreIds.LEFT_ARM), "Spec 11.6");
        assertFalse(port.watcherAppearances.getLast().isPartMissing(CoreIds.LEFT_ARM));
        assertTrue(runtime.resolveAppearance(player).isPartMissing(CoreIds.LEFT_ARM));
        assertEquals(noLeftArm, port.ownerPackets.getLast());
    }

    @Test
    void trackersAreUpdatedWhenOnlyTheConcealmentChanges() {
        InMemoryBodyPort port = new InMemoryBodyPort();
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(port);
        FakeHolder player = new FakeHolder(UUID.randomUUID(), false, false);
        player.body = BodyState.empty().withPartState(runtime.serverDataPack().schema(), CoreIds.LEFT_ARM,
                CorePartState.MISSING);
        runtime.onStartTracking(new FakeHolder(UUID.randomUUID(), false, false), player);
        assertTrue(port.watcherAppearances.getLast().isPartMissing(CoreIds.LEFT_ARM));

        runtime.syncAppearanceIfChanged(player);
        assertTrue(port.trackerAppearances.isEmpty(), "nothing changed since the watcher got it");

        player.conceals = List.of(HIDE_STUMP);
        runtime.syncAppearanceIfChanged(player);
        runtime.syncAppearanceIfChanged(player);
        assertEquals(1, port.trackerAppearances.size());
        assertFalse(port.trackerAppearances.getLast().isPartMissing(CoreIds.LEFT_ARM));

        player.conceals = List.of();
        runtime.onStartTracking(new FakeHolder(UUID.randomUUID(), false, false), player);
        runtime.commitRuntime(player, player.body);
        assertEquals(2, port.trackerAppearances.size(), "a new watcher must not hide the change from the others");
        assertTrue(port.trackerAppearances.getLast().isPartMissing(CoreIds.LEFT_ARM));
    }

    @Test
    void aCommitMadeWhileRefreshingIsTheLastStateTheOwnerGets() {
        InMemoryBodyPort port = new InMemoryBodyPort();
        BodyRuntime<FakeHolder> runtime = new BodyRuntime<>(port);
        BodySchema schema = runtime.serverDataPack().schema();
        BodyState outer = BodyState.empty().withPartState(schema, CoreIds.HEART, CorePartState.MISSING);
        BodyState nested = outer.withResources(Map.of(CoreIds.id("energy"), new PoolResourceRecord(3.0, 10L)));

        FakeHolder afterBody = new FakeHolder(UUID.randomUUID(), false, false);
        port.onRefresh = () -> runtime.commitRuntime(afterBody, nested);
        runtime.commitBody(afterBody, outer);
        assertEquals(nested, afterBody.body);
        assertEquals(nested, port.ownerPackets.getLast(), "commitBody");

        FakeHolder afterRuntime = new FakeHolder(UUID.randomUUID(), false, false);
        port.onRefresh = () -> runtime.commitRuntime(afterRuntime, nested);
        runtime.commitRuntime(afterRuntime, outer);
        assertEquals(nested, port.ownerPackets.getLast(), "commitRuntime");

        BodyState armless = outer.withPartState(schema, CoreIds.LEFT_ARM, CorePartState.MISSING);
        BodyState nestedArmless = armless.withResources(nested.resources());
        FakeHolder newAppearance = new FakeHolder(UUID.randomUUID(), false, false);
        port.onRefresh = () -> newAppearance.body = nestedArmless;
        runtime.commitRuntime(newAppearance, armless);
        assertEquals(nestedArmless, port.ownerPackets.getLast(), "commitRuntime with a changed appearance");
    }
}
