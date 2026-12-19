package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.AnatomicaGameTests.createConnectedMockServerPlayer;

import io.github.danielosipov.anatomica.api.inspection.BodyInspection;
import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import io.github.danielosipov.anatomica.internal.inspection.InspectionPayloads.SyncInspected;
import io.github.danielosipov.anatomica.internal.inspection.InspectionServiceImpl;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * M6 inspection sessions (Spec 13): the full body goes only to the viewer, resyncs on change, and ends with an
 * empty state. Each test uses its own service with a capturing sender; tracking is the production check only in
 * {@link #m6_inspectionRequiresTrackingAndABodyTarget}.
 */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class InspectionGameTests {
    private static final int SETTLE_TICKS = 5;
    private static final int SECTION_BLOCKS = 16;

    private InspectionGameTests() {}

    private record Sent(ServerPlayer to, SyncInspected payload) {}

    private static InspectionServiceImpl capturing(List<Sent> sent) {
        return new InspectionServiceImpl((to, payload) -> sent.add(new Sent(to, payload)), (viewer, target) -> true);
    }

    private static ServerPlayer patient(GameTestHelper helper, String name) {
        ServerPlayer patient = createConnectedMockServerPlayer(helper, name);
        AnatomicaGameTests.setPart(patient, CoreIds.RIGHT_ARM, CorePartState.MISSING);
        return patient;
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m6_openSendsTheFullBodyToTheViewerOnlyAndResyncs(GameTestHelper helper) {
        List<Sent> sent = new ArrayList<>();
        InspectionServiceImpl service = capturing(sent);
        ServerPlayer viewer = createConnectedMockServerPlayer(helper, "M6Viewer");
        ServerPlayer bystander = createConnectedMockServerPlayer(helper, "M6Bystander");
        ServerPlayer patient = patient(helper, "M6Patient");

        BodyInspection inspection = service.open(viewer, patient);
        helper.assertTrue(inspection.isOpen() && inspection.viewer() == viewer && inspection.target() == patient, "Open");
        helper.assertTrue(sent.size() == 1 && sent.getFirst().to() == viewer, "Exactly one payload, to the viewer");
        SyncInspected first = sent.getFirst().payload();
        helper.assertTrue(first.entityId() == patient.getId(), "Keyed by the target entity");
        helper.assertTrue(first.state().orElseThrow().parts().get(CoreIds.RIGHT_ARM).state() == CorePartState.MISSING,
                "Full state, including internal records");
        helper.assertTrue(service.find(viewer, patient).orElseThrow() == inspection, "find returns the session");
        helper.assertTrue(service.find(bystander, patient).isEmpty(), "No session for the bystander");

        BodyState changed = patient.getData(BodyAttachments.BODY);
        service.onBodySynced(patient, changed);
        helper.assertTrue(sent.size() == 2 && sent.get(1).to() == viewer, "A body sync resyncs the viewer");
        service.onBodySynced(bystander, bystander.getData(BodyAttachments.BODY));
        helper.assertTrue(sent.size() == 2, "Nobody inspects the bystander");
        helper.assertTrue(sent.stream().noneMatch(s -> s.to() == bystander), "The bystander never receives a body");

        helper.assertTrue(service.open(viewer, patient) == inspection, "Opening again returns the same session");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m6_corpsesCanBeInspected(GameTestHelper helper) {
        List<Sent> sent = new ArrayList<>();
        InspectionServiceImpl service = capturing(sent);
        ServerPlayer viewer = createConnectedMockServerPlayer(helper, "M6CorpseViewer");
        ServerPlayer owner = patient(helper, "M6CorpseOwner");
        owner.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        CorpseEntity corpse = CorpseEntity.create(helper.getLevel(), owner, owner.getData(BodyAttachments.BODY), List.of());
        helper.getLevel().addFreshEntity(corpse);

        service.open(viewer, corpse);
        SyncInspected payload = sent.getFirst().payload();
        helper.assertTrue(payload.entityId() == corpse.getId(), "Keyed by the corpse");
        helper.assertTrue(payload.state().orElseThrow().parts().get(CoreIds.RIGHT_ARM).state() == CorePartState.MISSING,
                "The corpse's full body");
        corpse.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m6_inspectionClosesOnStopTrackingLogoutReleaseAndClose(GameTestHelper helper) {
        List<Sent> sent = new ArrayList<>();
        InspectionServiceImpl service = capturing(sent);
        ServerPlayer viewer = createConnectedMockServerPlayer(helper, "M6Closer");
        ServerPlayer a = patient(helper, "M6TargetA");
        ServerPlayer b = patient(helper, "M6TargetB");

        BodyInspection first = service.open(viewer, a);
        service.onStopTracking(viewer, a);
        helper.assertTrue(!first.isOpen() && service.find(viewer, a).isEmpty(), "StopTracking closes");
        helper.assertTrue(sent.getLast().payload().state().isEmpty() && sent.getLast().payload().entityId() == a.getId(),
                "The viewer receives an empty state");
        int count = sent.size();
        service.onBodySynced(a, a.getData(BodyAttachments.BODY));
        helper.assertTrue(sent.size() == count, "No resync after close");
        service.onStopTracking(viewer, a);
        helper.assertTrue(sent.size() == count, "Closing twice sends nothing");

        service.open(viewer, a);
        service.open(viewer, b);
        count = sent.size();
        service.onViewerGone(viewer);
        helper.assertTrue(sent.size() == count + 2, "Logout/respawn closes every session of the viewer");
        helper.assertTrue(service.find(viewer, a).isEmpty() && service.find(viewer, b).isEmpty(), "All gone");

        BodyInspection released = service.open(viewer, a);
        count = sent.size();
        service.onReleased(viewer, a.getId());
        helper.assertTrue(!released.isOpen() && sent.size() == count, "A client release sends nothing back");

        BodyInspection closed = service.open(viewer, b);
        closed.close();
        helper.assertTrue(!closed.isOpen() && sent.getLast().payload().state().isEmpty(), "close() notifies the viewer");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m6_showValidationSendsMessagesUntilClosed(GameTestHelper helper) {
        List<Sent> sent = new ArrayList<>();
        InspectionServiceImpl service = capturing(sent);
        ServerPlayer viewer = createConnectedMockServerPlayer(helper, "M6Validator");
        ServerPlayer patient = patient(helper, "M6Validated");
        BodyInspection inspection = service.open(viewer, patient);

        ValidationMessage error = new ValidationMessage(ValidationMessage.Severity.ERROR, "anatomica:missing_part", 0,
                List.of("anatomica:right_arm"), Component.literal("Right arm is missing"));
        inspection.showValidation(new ValidationResult(List.of(error)));
        helper.assertTrue(sent.getLast().payload().messages().equals(List.of(error)), "Messages sent");
        service.onBodySynced(patient, patient.getData(BodyAttachments.BODY));
        helper.assertTrue(sent.getLast().payload().messages().equals(List.of(error)), "Messages kept on resync");

        inspection.close();
        int count = sent.size();
        inspection.showValidation(new ValidationResult(List.of(error)));
        helper.assertTrue(sent.size() == count, "A closed inspection sends nothing");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m6_inspectionRequiresTrackingAndABodyTarget(GameTestHelper helper) {
        ServerPlayer viewer = createConnectedMockServerPlayer(helper, "M6Rejected");
        ServerPlayer patient = patient(helper, "M6Untracked");
        Pig pig = EntityType.PIG.create(helper.getLevel());
        List<Sent> sent = new ArrayList<>();
        InspectionServiceImpl service = capturing(sent);

        assertRejected(helper, () -> service.open(viewer, viewer), "self");
        assertRejected(helper, () -> service.open(viewer, pig), "a non-body entity");
        // The production tracking check: a mock player that never joined tracks nobody.
        assertRejected(helper, () -> InspectionServiceImpl.INSTANCE.open(viewer, patient), "an untracked target");
        helper.assertTrue(sent.isEmpty() && InspectionServiceImpl.INSTANCE.find(viewer, patient).isEmpty(),
                "Nothing opened, nothing sent");
        helper.succeed();
    }

    /**
     * Opening needs the viewer to track the target entity, not merely to see its chunk: a spectator is never paired
     * with a non-spectator viewer, so no StopTracking would ever close such a session.
     */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m6_openRequiresEntityTrackingNotJustAVisibleChunk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer viewer = createConnectedMockServerPlayer(helper, "M6TrackViewer");
        ServerPlayer visible = patient(helper, "M6TrackVisible");
        ServerPlayer spectator = patient(helper, "M6TrackSpectator");
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
        List<ServerPlayer> added = List.of(viewer, visible, spectator);
        added.forEach(p -> p.moveTo(at));
        spectator.setGameMode(GameType.SPECTATOR);
        added.forEach(level::addNewPlayer);
        // Mock connections are never ticked and never acknowledge chunk batches; play the client's part so chunks
        // are sent and entities pair as for a real client.
        helper.onEachTick(() -> added.forEach(p -> {
            p.connection.chunkSender.sendNextChunks(p);
            p.connection.chunkSender.onChunkBatchReceivedByClient(PlayerChunkSender.MAX_CHUNKS_PER_TICK);
        }));
        // Pairing is refreshed when an entity changes chunk section, as real players do by moving.
        helper.runAfterDelay(SETTLE_TICKS, () -> List.of(visible, spectator)
                .forEach(p -> p.teleportTo(at.x() + SECTION_BLOCKS, at.y(), at.z())));
        helper.runAfterDelay(2 * SETTLE_TICKS, () -> {
            try {
                helper.assertTrue(level.getChunkSource().chunkMap.getPlayers(spectator.chunkPosition(), false)
                        .contains(viewer), "Precondition: the viewer sees the spectator's chunk");
                assertRejected(helper, () -> InspectionServiceImpl.INSTANCE.open(viewer, spectator),
                        "a target in a visible chunk that the viewer does not track");
                BodyInspection tracked = InspectionServiceImpl.INSTANCE.open(viewer, visible);
                helper.assertTrue(tracked.isOpen(), "A tracked target opens");
                tracked.close();
            } finally {
                added.forEach(p -> level.removePlayerImmediately(p, Entity.RemovalReason.DISCARDED));
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m6_syncInspectedPayloadRoundTrips(GameTestHelper helper) {
        ServerPlayer patient = patient(helper, "M6Codec");
        ValidationMessage warning = new ValidationMessage(ValidationMessage.Severity.WARNING, "anatomica:risky",
                ValidationMessage.BODY_WIDE, List.of(), Component.translatable("anatomica.test.key", "x"));
        SyncInspected open = new SyncInspected(42, Optional.of(patient.getData(BodyAttachments.BODY)), List.of(warning));
        SyncInspected closed = new SyncInspected(42, Optional.empty(), List.of());
        for (SyncInspected payload : List.of(open, closed)) {
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
            SyncInspected.STREAM_CODEC.encode(buf, payload);
            helper.assertTrue(SyncInspected.STREAM_CODEC.decode(buf).equals(payload), "Round trip: " + payload);
        }
        helper.succeed();
    }

    private static void assertRejected(GameTestHelper helper, Runnable open, String what) {
        try {
            open.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        helper.fail("Opening an inspection on " + what + " must be rejected");
    }
}
