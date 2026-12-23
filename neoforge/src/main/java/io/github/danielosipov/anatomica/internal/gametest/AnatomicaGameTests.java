package io.github.danielosipov.anatomica.internal.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.Functions;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.PartState;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.death.DeathRouter;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.body.LeglessLocomotionHandler;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.procedure.InstantPartState;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * In-engine NeoForge GameTests verifying Milestone M1 end-to-end.
 */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AnatomicaGameTests {
    private static final ResourceLocation TEST_SCALE_ID =
            ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "test_scale");

    private AnatomicaGameTests() {}

    public static void register(RegisterGameTestsEvent event) {
        event.register(AnatomicaGameTests.class);
        event.register(LifecycleAndDecayGameTests.class);
        event.register(RuntimeGameTests.class);
        event.register(DeficitDeathGameTests.class);
        event.register(InspectionGameTests.class);
        event.register(M61GameTests.class);
        event.register(M7GameTests.class);
        event.register(M8GameTests.class);
        event.register(M8ProcedureGameTests.class);
        event.register(AttachOnUseGameTests.class);
        event.register(M9GameTests.class);
        event.register(M9bGameTests.class);
        event.register(M10GameTests.class);
        M8GameTests.registerListeners();
        M8ProcedureGameTests.registerListeners();
        LifecycleAndDecayGameTests.registerListeners();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m1_naturalBodyAndApiView(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BodyView body = AnatomicaApi.body(player).orElseThrow();

        helper.assertTrue(body.parts().size() == 18, "Expected 16 parts + 2 regions = 18, got " + body.parts().size());
        helper.assertTrue(body.functions().size() == 12, "Expected 12 default functions, got " + body.functions().size());
        helper.assertTrue(body.hasFunction(Functions.CIRCULATION), "Expected circulation active");
        helper.assertTrue(body.isUnmodified(), "Expected fresh body unmodified");
        helper.assertTrue(!body.isAppearanceOnly(), "Server BodyView must not be appearance-only");
        helper.assertTrue(body.part(BodyParts.LEFT_ARM).orElseThrow().origin().orElseThrow() instanceof PartOrigin.Self,
                "Expected Self origin on natural arm");

        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m1_setAndInspectCommands(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M1CmdTester");
        var server = helper.getLevel().getServer();
        CommandSourceStack source = sp.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        var dispatcher = server.getCommands().getDispatcher();

        server.getCommands().performPrefixedCommand(source, "anatomica set anatomica:left_arm missing");
        BodyView afterArm = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(afterArm.part(BodyParts.LEFT_ARM).orElseThrow().isMissing(),
                "Expected left_arm missing after /anatomica set");
        helper.assertTrue(!afterArm.hasFunction(Functions.LEFT_HAND),
                "Expected left_hand function inactive when left_arm missing");

        // Shorthand part ID (without namespace)
        server.getCommands().performPrefixedCommand(source, "anatomica set left_leg missing");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().part(BodyParts.LEFT_LEG).orElseThrow().isMissing(),
                "Expected shorthand left_leg resolved to anatomica:left_leg");

        // Inspect executes cleanly
        int inspectResult = dispatcher.execute("anatomica inspect", source);
        helper.assertTrue(inspectResult == 1, "Expected /anatomica inspect to succeed");

        // Negative path: non-removable brain must fail
        boolean rejected = false;
        try {
            dispatcher.execute("anatomica set anatomica:brain missing", source);
        } catch (Exception expected) {
            rejected = true;
        }
        helper.assertTrue(rejected, "Expected /anatomica set anatomica:brain missing to be rejected");

        // Restore natural
        server.getCommands().performPrefixedCommand(source, "anatomica set anatomica:left_arm natural");
        server.getCommands().performPrefixedCommand(source, "anatomica set anatomica:left_leg natural");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().isUnmodified(),
                "Expected body restored to unmodified natural state");
        helper.succeed();
    }

    /** {@code set} is an instant procedure (Spec 19.1): it cascades extensions and leaves no orphaned instances. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m6_setCommandRunsAsInstantProcedure(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M6SetTester");
        CommandSourceStack source = sp.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        var dispatcher = helper.getLevel().getServer().getCommands().getDispatcher();
        helper.assertTrue(dispatcher.execute("anatomica install anatomica_example:cyber_arm \"anatomica:right_arm\"", source) == 1,
                "Install cyber arm");
        helper.assertTrue(dispatcher.execute("anatomica install anatomica_example:arm_blade", source) == 1, "Install blade");

        helper.assertTrue(dispatcher.execute("anatomica set anatomica:right_arm missing", source) == 1, "set missing");
        BodyView missing = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(missing.part(BodyParts.RIGHT_ARM).orElseThrow().isMissing(), "Arm missing");
        helper.assertTrue(missing.implants().isEmpty(), "Blade cascaded with its host, got " + missing.implants());

        helper.assertTrue(dispatcher.execute("anatomica install anatomica_example:cyber_arm \"anatomica:right_arm\"", source) == 1,
                "Reinstall cyber arm");
        helper.assertTrue(dispatcher.execute("anatomica set anatomica:right_arm natural", source) == 1, "set natural");
        BodyView natural = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(natural.isUnmodified() && natural.implants().isEmpty(),
                "Replacement swapped for the patient's own arm, got " + natural.implants());
        helper.assertTrue(dispatcher.execute("anatomica set anatomica:right_arm natural", source) == 1,
                "Setting the current state again is a no-op success");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m1_leglessHitboxForcedPoseAndScale(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M1LeglessTester");
        sp.setGameMode(GameType.SURVIVAL);
        sp.moveTo(helper.absoluteVec(new Vec3(2.5, 2.0, 2.5)));

        // Healthy player: external forcedPose set by another mod/command must NOT be wiped by updateLeglessPose
        sp.setForcedPose(Pose.CROUCHING);
        LeglessLocomotionHandler.updateLeglessPose(sp);
        helper.assertTrue(sp.getForcedPose() == Pose.CROUCHING,
                "Expected external forcedPose preserved for healthy player, got " + sp.getForcedPose());
        sp.setForcedPose(null);

        // One leg missing blocks sprinting (even if sprint flag is set)
        setPart(sp, CoreIds.LEFT_LEG, CorePartState.MISSING);
        helper.assertTrue(LeglessLocomotionHandler.isSprintBlocked(sp),
                "Expected sprinting blocked with one missing leg");
        sp.setSprinting(true);
        LeglessLocomotionHandler.reconcile(sp);
        helper.assertTrue(!sp.isSprinting(),
                "Expected reconcile() to clear sprint with one missing leg");

        setPart(sp, CoreIds.RIGHT_LEG, CorePartState.MISSING);
        helper.assertTrue(LeglessLocomotionHandler.isSprintBlocked(sp),
                "Expected sprinting blocked when legless");

        // Steady-state reconcile() must NOT re-dirty attributes every tick
        sp.getAttributes().getAttributesToSync().clear();
        LeglessLocomotionHandler.reconcile(sp);
        helper.assertTrue(sp.getAttributes().getAttributesToSync().isEmpty(),
                "Expected steady-state reconcile() not to mark attributes dirty for sync");

        helper.assertTrue(Math.abs(sp.getBbHeight() - 1.125F) < 0.02F,
                "Expected legless standing height ~1.125, got " + sp.getBbHeight());
        helper.assertTrue(Math.abs(sp.getEyeHeight() - 0.95F) < 0.02F,
                "Expected legless eye height ~0.95, got " + sp.getEyeHeight());

        // Holding Shift when legless shrinks pose immediately to 0.88 for entering 1-block tunnels
        sp.setShiftKeyDown(true);
        LeglessLocomotionHandler.updateLeglessPose(sp);
        helper.assertTrue(sp.getPose() == Pose.CROUCHING,
                "Expected CROUCHING pose when holding Shift while legless, got " + sp.getPose());
        helper.assertTrue(Math.abs(sp.getBbHeight() - 0.88F) < 0.02F,
                "Expected legless crouch height ~0.88 for 1-block tunnel entry, got " + sp.getBbHeight());
        sp.setShiftKeyDown(false);
        LeglessLocomotionHandler.updateLeglessPose(sp);

        // 1-block tunnel clearance: roof block at y=3 over floor y=1 -> 1-block gap at y=2
        helper.setBlock(new BlockPos(2, 3, 2), Blocks.STONE);
        sp.setPose(Pose.STANDING);
        LeglessLocomotionHandler.updateLeglessPose(sp);
        helper.assertTrue(sp.getForcedPose() == Pose.CROUCHING,
                "Expected forced CROUCHING under 1-block ceiling, got " + sp.getForcedPose());
        sp.refreshDimensions();
        helper.assertTrue(sp.getBbHeight() < 1.0F,
                "Expected crouching hitbox < 1.0 block, got " + sp.getBbHeight());

        // Clear ceiling and apply scale = 1.425
        helper.setBlock(new BlockPos(2, 3, 2), Blocks.AIR);
        LeglessLocomotionHandler.updateLeglessPose(sp);
        var scaleAttr = sp.getAttribute(Attributes.SCALE);
        helper.assertTrue(scaleAttr != null, "SCALE attribute missing");
        scaleAttr.addTransientModifier(new AttributeModifier(
                TEST_SCALE_ID, 0.425, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        sp.setPose(Pose.STANDING);
        sp.refreshDimensions();
        helper.assertTrue(Math.abs(sp.getBbHeight() - (1.125F * 1.425F)) < 0.03F,
                "Expected scaled legless height ~1.603, got " + sp.getBbHeight());

        // Transient speed modifier active in Survival, suspended in Creative
        helper.assertTrue(sp.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(LeglessLocomotionHandler.SPEED_MODIFIER_ID),
                "Expected legless speed modifier in Survival");
        sp.setGameMode(GameType.CREATIVE);
        LeglessLocomotionHandler.reconcile(sp);
        helper.assertTrue(!LeglessLocomotionHandler.isSprintBlocked(sp),
                "Expected sprinting allowed in Creative");
        helper.assertTrue(!sp.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(LeglessLocomotionHandler.SPEED_MODIFIER_ID),
                "Expected legless speed modifier suspended in Creative");

        // Restore legs in Survival -> forced pose and modifiers cleared
        sp.setGameMode(GameType.SURVIVAL);
        setPart(sp, CoreIds.LEFT_LEG, CorePartState.NATURAL);
        setPart(sp, CoreIds.RIGHT_LEG, CorePartState.NATURAL);
        helper.assertTrue(sp.getForcedPose() == null, "Expected forcedPose cleared on restore");
        helper.assertTrue(!sp.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(LeglessLocomotionHandler.SPEED_MODIFIER_ID),
                "Expected speed modifier removed on restore");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m1_deathCloneAndAppearancePrivacy(GameTestHelper helper) {
        BodyState state = new BodyState(
                BodyState.FORMAT_VERSION,
                Map.of(
                        CoreIds.LEFT_EYE, new PartRecord(
                                CorePartState.MISSING,
                                OriginRecord.SELF,
                                Optional.empty(),
                                Map.of(CoreIds.PERMANENT_MARKER, "")
                        ),
                        CoreIds.RIGHT_ARM, new PartRecord(
                                CorePartState.MISSING,
                                OriginRecord.SELF,
                                Optional.empty(),
                                Map.of()
                        ),
                        CoreIds.HEART, new PartRecord(
                                CorePartState.MISSING,
                                OriginRecord.SELF,
                                Optional.empty(),
                                Map.of()
                        )
                ),
                Map.of(AnatomicaId.parse("spacemarine:astartes_path"), "1"),
                Map.of(),
                10L,
                10L,
                Map.of(),
                Map.of()
        );

        BodyAppearance appearance = BodyEvaluator.evaluate(state, AnatomicaDataPack.builtInDefault().schema(), UUID.randomUUID(), Set.of())
                .appearance();
        helper.assertTrue(appearance.isPartMissing(CoreIds.RIGHT_ARM), "Right arm missing in appearance");
        helper.assertTrue(!appearance.visibleParts().containsKey(CoreIds.HEART),
                "Internal heart must not be exposed in BodyAppearance");
        helper.assertTrue(!appearance.visibleParts().containsKey(CoreIds.LEFT_EYE),
                "Internal left_eye must not be exposed in BodyAppearance");

        BodyState afterDeathNoKeep = io.github.danielosipov.anatomica.core.death.DeathRouter.route(state,
                AnatomicaDataPack.builtInDefault(), Map.of(), false, false, false, UUID.randomUUID(), BodyClock.fixed(0L, 0L)).respawnBody();
        helper.assertTrue(afterDeathNoKeep.markers().containsKey(AnatomicaId.parse("spacemarine:astartes_path")),
                "Body marker must survive death");
        helper.assertTrue(afterDeathNoKeep.parts().get(CoreIds.LEFT_EYE).state() == CorePartState.MISSING,
                "Permanent-marked missing part must stay missing on death");
        helper.assertTrue(!afterDeathNoKeep.parts().containsKey(CoreIds.RIGHT_ARM),
                "Unmarked missing right_arm must reset to natural on keepInventory=false death");
        helper.assertTrue(!afterDeathNoKeep.parts().containsKey(CoreIds.HEART),
                "Unmarked missing heart must reset to natural on keepInventory=false death");

        // Verify Data Attachment attaches cleanly to a player
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setData(BodyAttachments.BODY, afterDeathNoKeep);
        helper.assertTrue(AnatomicaApi.body(player).orElseThrow().part(BodyParts.LEFT_EYE).orElseThrow().isMissing(),
                "Expected attached body state reflected via AnatomicaApi");

        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m2_procedureCommandsRoundTrip(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M2CmdTester");
        var server = helper.getLevel().getServer();
        CommandSourceStack source = sp.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        var dispatcher = server.getCommands().getDispatcher();
        ResourceLocation blade = ResourceLocation.fromNamespaceAndPath("anatomica_example", "arm_blade");

        boolean noSlot = false;
        try {
            dispatcher.execute("anatomica install anatomica_example:arm_blade", source);
        } catch (CommandSyntaxException expected) {
            noSlot = true;
        }
        helper.assertTrue(noSlot, "Blade needs an arm mount; natural body has none");

        boolean badPart = false;
        try {
            dispatcher.execute("anatomica install anatomica_example:cyber_arm \"Bad Part\"", source);
        } catch (CommandSyntaxException expected) {
            badPart = true;
        }
        helper.assertTrue(badPart, "A malformed part ID is a syntax error, not a crash");

        helper.assertTrue(dispatcher.execute("anatomica install anatomica_example:cyber_arm \"anatomica:right_arm\"", source) == 1,
                "Install cyber arm");
        helper.assertTrue(dispatcher.execute("anatomica install anatomica_example:arm_blade", source) == 1,
                "Blade auto-picks a free arm mount");
        BodyView body = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(body.part(BodyParts.RIGHT_ARM).orElseThrow().isReplaced(), "Arm replaced");
        helper.assertTrue(body.implants().size() == 2, "Arm + blade installed");

        helper.assertTrue(dispatcher.execute("anatomica validate remove \"anatomica:right_arm\"", source) == 1, "Dry run ok");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().implants().size() == 2, "validate changes nothing");

        helper.assertTrue(dispatcher.execute("anatomica remove \"anatomica:right_arm\"", source) == 1, "Remove arm");
        BodyView after = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(after.part(BodyParts.RIGHT_ARM).orElseThrow().isMissing() && after.implants().isEmpty(),
                "Arm missing, blade cascaded");
        boolean bladeReturned = false;
        for (int i = 0; i < sp.getInventory().getContainerSize(); i++) {
            bladeReturned |= blade.equals(AnatomicaApi.items().implantId(sp.getInventory().getItem(i)).orElse(null));
        }
        helper.assertTrue(bladeReturned, "Removed implants go to the target's inventory");

        helper.assertTrue(dispatcher.execute("anatomica marker add anatomica_example:path", source) == 1, "Body marker");
        helper.assertTrue(dispatcher.execute("anatomica marker add anatomica:permanent part anatomica:left_eye", source) == 1,
                "Part marker");
        BodyView marked = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(marked.hasMarker(ResourceLocation.fromNamespaceAndPath("anatomica_example", "path")), "Body marker set");
        helper.assertTrue(marked.part(BodyParts.LEFT_EYE).orElseThrow().hasMarker(ResourceLocation.fromNamespaceAndPath("anatomica", "permanent")), "Part marker set");
        helper.assertTrue(dispatcher.execute("anatomica marker remove anatomica_example:path", source) == 1, "Marker removed");
        helper.assertTrue(dispatcher.execute("anatomica marker remove anatomica_example:path", source) == 0,
                "Removing an absent marker is blocked");

        helper.assertTrue(dispatcher.execute("anatomica data dump implant anatomica_example:battery", source) == 1, "dump implant");
        helper.assertTrue(dispatcher.execute("anatomica data dump body", source) == 1, "dump body");
        helper.assertTrue(dispatcher.execute("anatomica data dump slot_category", source) == 1, "dump categories");
        helper.assertTrue(dispatcher.execute("anatomica inspect", source) == 1, "inspect");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m2_unknownImplantsArePreservedAndIgnored(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M2GhostTester");
        UUID ghost = UUID.randomUUID();
        AnatomicaId ghostId = AnatomicaId.of("removed_mod", "ghost_arm");
        BodyState state = new BodyState(BodyState.FORMAT_VERSION,
                Map.of(CoreIds.LEFT_ARM, new PartRecord(CorePartState.REPLACED, OriginRecord.SELF, Optional.of(ghost), Map.of())),
                Map.of(),
                Map.of(ghost, new io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord(ghost, ghostId,
                        io.github.danielosipov.anatomica.core.body.ImplantKind.REPLACEMENT, "anatomica:left_arm",
                        Optional.empty(), 0L, 0L, 0L, 0.0, Map.of())),
                0L, 0L, Map.of(), Map.of());
        AnatomicaRuntime.body().commitBody(sp, state);

        BodyView body = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(body.part(BodyParts.LEFT_ARM).orElseThrow().isNatural(), "Unknown replacement behaves as natural");
        helper.assertTrue(body.hasFunction(Functions.LEFT_HAND), "left_hand still provided");
        var inst = body.implants().getFirst();
        helper.assertTrue(!inst.known() && !inst.active(), "Instance is preserved but unknown");
        helper.assertTrue(sp.getData(BodyAttachments.BODY).implants().containsKey(ghost), "Storage keeps the instance");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m2_datapackSyncPayloadFitsWith200Implants(GameTestHelper helper) {
        AnatomicaDataPack base = AnatomicaRuntime.body().serverDataPack();
        var template = base.implant(AnatomicaId.of("anatomica_example", "cyber_arm")).orElseThrow();
        Map<AnatomicaId, io.github.danielosipov.anatomica.core.implant.ImplantDefinition> many = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 200; i++) {
            AnatomicaId id = AnatomicaId.of("bulk", "implant_" + i);
            many.put(id, io.github.danielosipov.anatomica.core.implant.ImplantDefinition.builder(id, template.kind())
                    .targets(template.targets())
                    .slotCategories(template.slotCategories())
                    .tags(template.tags())
                    .providedSlots(template.providedSlots())
                    .inheritFunctions(template.inheritFunctions())
                    .providedFunctions(template.providedFunctions())
                    .effects(template.effects())
                    .customModelData(template.customModelData())
                    .rawJson(template.rawJson())
                    .build());
        }
        AnatomicaDataPack pack = base.with(DatapackSections.IMPLANTS, many);
        var buf = io.netty.buffer.Unpooled.buffer();
        io.github.danielosipov.anatomica.internal.network.BodyStreamCodecs.DATAPACK_STREAM_CODEC.encode(buf, pack);
        int bytes = buf.readableBytes();
        AnatomicaMod.LOGGER.info("Datapack sync payload with 200 implants: {} bytes", bytes);
        AnatomicaDataPack decoded = io.github.danielosipov.anatomica.internal.network.BodyStreamCodecs.DATAPACK_STREAM_CODEC.decode(buf);
        helper.assertTrue(decoded.implants().size() == 200, "All implants decode");
        helper.assertTrue(decoded.models().equals(pack.models()), "Model configs survive the JSON round trip");
        helper.assertTrue(decoded.implants().values().iterator().next().condition().isEmpty(), "Conditions stay server-side");
        helper.assertTrue(bytes < 1_048_576, "Payload must stay below the 1 MiB custom payload limit, was " + bytes);
        helper.succeed();
    }

    static ServerPlayer createConnectedMockServerPlayer(GameTestHelper helper, String name) {
        var level = helper.getLevel();
        var server = level.getServer();
        var profile = new GameProfile(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes()), name);
        var sp = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        var conn = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(conn);
        sp.connection = new ServerGamePacketListenerImpl(server, conn, sp, CommonListenerCookie.createInitial(profile, false));
        return sp;
    }

    /** Test fixture: sets a part through the {@code set} instant procedure, failing loudly if it is rejected. */
    static void setPart(Entity patient, AnatomicaId part, CorePartState state) {
        ValidationResult result = InstantPartState.set(patient, IdConvert.toMc(part),
                state == CorePartState.MISSING ? PartState.MISSING : PartState.NATURAL);
        if (!result.isValid()) {
            throw new IllegalStateException("set " + part + " " + state + " rejected: " + result.errors());
        }
    }
}
