package io.github.danielosipov.anatomica.example;

import com.mojang.authlib.GameProfile;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.Functions;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.PartView;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.item.ItemService;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureEvent;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSource;
import io.github.danielosipov.anatomica.api.procedure.ProcedureRejectedException;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * API-only GameTests verifying third-party consumer integration strictly via {@code anatomica-api}.
 */
@GameTestHolder(AnatomicaExampleMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExampleApiGameTests {
    private ExampleApiGameTests() {}

    public static void register(RegisterGameTestsEvent event) {
        event.register(ExampleApiGameTests.class);
        event.register(ExampleProcedureLifecycleGameTests.class);
        ExampleProcedureLifecycleGameTests.registerListeners();
        event.register(ExampleRuntimeGameTests.class);
        event.register(ExampleDeathGameTests.class);
        ExampleRuntimeGameTests.registerListeners();
        event.register(ExampleEffectsGameTests.class);
        event.register(ExampleSurgeryGameTests.class);
        ExampleSurgeryGameTests.registerListeners();
        ExampleEffectsGameTests.registerListeners();
        event.register(ExampleMobBodyGameTests.class);
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_apiQueriesWorkWithoutInternals(GameTestHelper helper) {
        helper.assertTrue(AnatomicaApi.isAvailable(), "AnatomicaApi should be available at runtime");

        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BodyView body = AnatomicaApi.body(player).orElseThrow();

        helper.assertTrue(body.isUnmodified(), "Fresh player should be unmodified");
        helper.assertTrue(!body.isAppearanceOnly(), "Server BodyView should not be appearance-only");
        helper.assertTrue(body.hasFunction(Functions.LEFT_HAND), "LEFT_HAND should be active");
        helper.assertTrue(body.hasFunction(Functions.CIRCULATION), "CIRCULATION should be active");
        helper.assertTrue(body.functions().size() == 12, "Expected 12 default functions");

        PartView leftArm = body.part(BodyParts.LEFT_ARM).orElseThrow();
        helper.assertTrue(leftArm.isNatural(), "LEFT_ARM should be natural");
        helper.assertTrue(leftArm.origin().orElseThrow() instanceof PartOrigin.Self, "LEFT_ARM origin should be Self");
        helper.assertTrue(AnatomicaExampleMod.canSeeLeftAndHasLeftArm(player), "Helper query should return true");
        helper.assertTrue(AnatomicaExampleMod.isPureNaturalLeftArm(player), "Pure natural arm helper should return true");

        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, 2, 1, 2);
        helper.assertTrue(AnatomicaApi.body(pig).isEmpty(), "Non-player mobs must not have a body in MVP");

        helper.succeed();
    }

    static ResourceLocation ex(String path) {
        return ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID, path);
    }

    /** A machine stand-in that always holds the needed items. */
    static final ProcedureItemSource BENCH = new ProcedureItemSource() {
        @Override
        public boolean has(ItemStack expected) {
            return true;
        }

        @Override
        public void take(ItemStack expected) {
        }
    };

    static ServerPlayer patient(GameTestHelper helper, String name) {
        var level = helper.getLevel();
        var server = level.getServer();
        var profile = new GameProfile(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes()), name);
        var sp = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        var conn = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(conn);
        sp.connection = new ServerGamePacketListenerImpl(server, conn, sp, CommonListenerCookie.createInitial(profile, false));
        return sp;
    }

    static ValidationResult runAll(ServerPlayer sp, ProcedureItemSource source, ProcedureStep... steps) {
        Procedure.Builder builder = Procedure.builder(sp).source(source).sink(AnatomicaApi.procedures().inventorySink(sp));
        for (ProcedureStep step : steps) {
            builder.step(step);
        }
        Procedure op = builder.build();
        ValidationResult check = AnatomicaApi.procedures().validate(op);
        if (!check.isValid()) {
            return check;
        }
        return AnatomicaApi.procedures().start(op, check.warnings()).complete();
    }

    static boolean inventoryHas(ServerPlayer sp, java.util.function.Predicate<ItemStack> match) {
        for (int i = 0; i < sp.getInventory().getContainerSize(); i++) {
            if (match.test(sp.getInventory().getItem(i))) {
                return true;
            }
        }
        return false;
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_replacementExtensionAndCascadeFromInventory(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExCyborg");
        ItemService items = AnatomicaApi.items();
        sp.getInventory().add(items.createImplant(ex("cyber_arm")));
        sp.getInventory().add(items.createImplant(ex("arm_blade")));

        ProcedureStep.Replace arm = ProcedureStep.replace(items.createImplant(ex("cyber_arm")), BodyParts.RIGHT_ARM);
        ProcedureStep.AddExtension blade = ProcedureStep.addExtension(items.createImplant(ex("arm_blade")),
                new SlotAddress.ImplantSlot(arm.instanceId(), "forearm"));
        ValidationResult installed = runAll(sp, AnatomicaApi.procedures().inventorySource(sp), arm, blade);
        helper.assertTrue(installed.isValid(), "Install should succeed: " + installed.messages());

        BodyView body = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(body.part(BodyParts.RIGHT_ARM).orElseThrow().isReplaced(), "Right arm replaced");
        helper.assertTrue(body.hasFunction(Functions.RIGHT_HAND), "Replacement inherits right_hand");
        helper.assertTrue(body.countImplantsWithTag(ex("mechanical")) == 2, "Two mechanical implants");
        helper.assertTrue(body.implant(blade.instanceId()).orElseThrow().address()
                .equals(new SlotAddress.ImplantSlot(arm.instanceId(), "forearm")), "Blade sits in the arm's forearm slot");
        helper.assertTrue(!inventoryHas(sp, s -> items.implantId(s).isPresent()), "Implants were taken from the inventory");
        helper.assertTrue(inventoryHas(sp, s -> items.bodyPartId(s).filter(BodyParts.RIGHT_ARM::equals).isPresent()
                        && items.origin(s).filter(o -> o.isSelfFor(sp.getUUID())).isPresent()),
                "Removed natural arm went to the inventory, tagged with its owner");

        Procedure removal = Procedure.builder(sp).source(BENCH).sink(AnatomicaApi.procedures().inventorySink(sp))
                .step(ProcedureStep.remove(BodyParts.RIGHT_ARM)).build();
        ValidationResult check = AnatomicaApi.procedures().validate(removal);
        List<String> warnings = check.warnings().stream().map(ValidationMessage::code).toList();
        helper.assertTrue(warnings.equals(List.of("cascade_removal", "function_lost")), "Warnings: " + warnings);
        boolean rejected = false;
        try {
            AnatomicaApi.procedures().start(removal, List.of());
        } catch (ProcedureRejectedException expected) {
            rejected = true;
        }
        helper.assertTrue(rejected, "Unacknowledged warnings must reject the start");
        helper.assertTrue(AnatomicaApi.procedures().start(removal, check.warnings()).complete().isValid(), "Removal completes");

        BodyView after = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(after.part(BodyParts.RIGHT_ARM).orElseThrow().isMissing(), "Arm missing");
        helper.assertTrue(after.implants().isEmpty(), "Blade cascaded with its host");
        helper.assertTrue(inventoryHas(sp, s -> items.implantId(s).filter(ex("arm_blade")::equals).isPresent()),
                "Cascaded blade returned to the inventory");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_secondaryHeartDuplicatesPatchesAndConditions(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExMarine");
        ItemService items = AnatomicaApi.items();
        SlotAddress bayA = new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a");
        SlotAddress bayB = new SlotAddress.PartSlot(BodyParts.TORSO, "bay_b");

        helper.assertTrue(runAll(sp, BENCH,
                ProcedureStep.remove(BodyParts.HEART),
                ProcedureStep.addExtension(items.createImplant(ex("secondary_heart")), bayA)).isValid(), "Heart swap");
        BodyView body = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(body.part(BodyParts.HEART).orElseThrow().isMissing(), "Primary heart missing");
        helper.assertTrue(body.hasFunction(Functions.CIRCULATION), "Secondary heart provides circulation");

        ValidationResult second = runAll(sp, BENCH, ProcedureStep.addExtension(items.createImplant(ex("secondary_heart")), bayB));
        helper.assertTrue(second.errors().stream().anyMatch(m -> m.code().equals("condition_failed")),
                "Second secondary heart violates not has_implant(self): " + second.messages());

        ServerPlayer other = patient(helper, "ExBatteries");
        ProcedureStep.AddExtension b1 = ProcedureStep.addExtension(items.createImplant(ex("battery")), bayA);
        ProcedureStep.AddExtension b2 = ProcedureStep.addExtension(items.createImplant(ex("battery")), bayB);
        helper.assertTrue(runAll(other, BENCH, b1, b2).isValid(), "Duplicate batteries in distinct bays");
        BodyView batteries = AnatomicaApi.body(other).orElseThrow();
        helper.assertTrue(!b1.instanceId().equals(b2.instanceId()) && batteries.implants().size() == 2, "Distinct instances");
        helper.assertTrue(batteries.countImplantsWithTag(ex("power")) == 2, "implant_patches added the power tag");
        helper.assertTrue(!batteries.isFree(bayA) && !batteries.isFree(bayB), "Both bays occupied");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_inventorySourceCountsItemsAcrossSteps(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExOneBattery");
        ItemService items = AnatomicaApi.items();
        sp.getInventory().add(items.createImplant(ex("battery")));
        ProcedureStep.AddExtension b1 = ProcedureStep.addExtension(items.createImplant(ex("battery")),
                new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a"));
        ProcedureStep.AddExtension b2 = ProcedureStep.addExtension(items.createImplant(ex("battery")),
                new SlotAddress.PartSlot(BodyParts.TORSO, "bay_b"));

        ValidationResult oneItem = runAll(sp, AnatomicaApi.procedures().inventorySource(sp), b1, b2);
        helper.assertTrue(oneItem.errors().stream().anyMatch(m -> m.code().equals("source_missing_item") && m.stepIndex() == 1),
                "Two steps need two batteries: " + oneItem.messages());
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().implants().isEmpty(), "Nothing installed for free");

        sp.getInventory().add(items.createImplant(ex("battery")));
        ValidationResult twoItems = runAll(sp, AnatomicaApi.procedures().inventorySource(sp), b1, b2);
        helper.assertTrue(twoItems.isValid(), "Two batteries suffice: " + twoItems.messages());
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().implants().size() == 2, "Both installed");
        helper.assertTrue(!inventoryHas(sp, s -> items.implantId(s).isPresent()), "Both batteries consumed");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_failingSinkDoesNotLeaveBodyLocked(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExBrokenSink");
        Procedure removal = Procedure.builder(sp).source(BENCH)
                .sink(stack -> {
                    throw new IllegalStateException("machine jammed");
                })
                .step(ProcedureStep.remove(BodyParts.LEFT_EYE)).build();
        ValidationResult check = AnatomicaApi.procedures().validate(removal);
        boolean thrown = false;
        try {
            AnatomicaApi.procedures().start(removal, check.warnings()).complete();
        } catch (IllegalStateException expected) {
            thrown = true;
        }
        helper.assertTrue(thrown, "The sink's exception propagates to the caller");

        ValidationResult next = runAll(sp, BENCH, ProcedureStep.addExtension(
                AnatomicaApi.items().createImplant(ex("battery")), new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a")));
        helper.assertTrue(next.isValid(), "Body must not stay locked after a failed completion: " + next.messages());
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_failingSinkStillGetsTheOtherItems(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExJammedOnce");
        List<ItemStack> offered = new ArrayList<>();
        Procedure removal = Procedure.builder(sp).source(BENCH)
                .sink(stack -> {
                    offered.add(stack);
                    if (offered.size() == 1) {
                        throw new IllegalStateException("machine jammed");
                    }
                })
                .step(ProcedureStep.remove(BodyParts.LEFT_EYE))
                .step(ProcedureStep.remove(BodyParts.RIGHT_EYE)).build();
        ValidationResult check = AnatomicaApi.procedures().validate(removal);
        List<ProcedureEvent.Complete> completed = new ArrayList<>();
        Consumer<ProcedureEvent.Complete> listener = event -> {
            if (event.procedure() == removal) {
                completed.add(event);
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        boolean thrown = false;
        try {
            AnatomicaApi.procedures().start(removal, check.warnings()).complete();
        } catch (IllegalStateException expected) {
            thrown = true;
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        helper.assertTrue(thrown, "The sink's exception propagates to the caller");
        helper.assertTrue(offered.size() == 2, "Both removed eyes reach the sink, got " + offered);
        helper.assertTrue(completed.size() == 1, "The body changed, so the procedure completed");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_customConditionTypeAndValidateHook(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExChip");
        ItemService items = AnatomicaApi.items();
        SlotAddress bayA = new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a");
        SlotAddress bayB = new SlotAddress.PartSlot(BodyParts.TORSO, "bay_b");

        Procedure chipFirst = Procedure.builder(sp).source(BENCH).sink(ProcedureItemSink.CONSUME)
                .step(ProcedureStep.addExtension(items.createImplant(ex("overclock_chip")), bayA)).build();
        helper.assertTrue(AnatomicaApi.procedures().validate(chipFirst).isValid(), "Chip allowed on a body without mechanical implants");

        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.addExtension(items.createImplant(ex("battery")), bayB)).isValid(),
                "Battery installs");
        ValidationResult blocked = AnatomicaApi.procedures().validate(chipFirst);
        helper.assertTrue(blocked.errors().stream().anyMatch(m -> m.code().equals("condition_failed")
                        && m.args().contains(AnatomicaExampleMod.MOD_ID + ":tagged_at_most")),
                "Custom condition type blocks the chip: " + blocked.messages());

        Procedure withSurgeon = Procedure.builder(sp).surgeon(sp).source(BENCH).sink(ProcedureItemSink.CONSUME)
                .step(new ProcedureStep.AddMarker(ex("checked"), Optional.empty(), "")).build();
        ValidationResult risky = AnatomicaApi.procedures().validate(withSurgeon);
        helper.assertTrue(risky.warnings().stream().anyMatch(m -> m.code().equals(AnatomicaExampleMod.SURGICAL_RISK_CODE.toString())),
                "Validate hook adds a surgical-risk warning");
        helper.assertTrue(AnatomicaApi.procedures().start(withSurgeon, risky.warnings()).complete().isValid(), "Marker added");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().hasMarker(ex("checked")), "Body marker visible via BodyView");
        helper.succeed();
    }
}
