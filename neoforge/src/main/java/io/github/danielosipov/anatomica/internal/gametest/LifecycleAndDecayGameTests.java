package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.AnatomicaGameTests.createConnectedMockServerPlayer;

import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.decay.Freshness;
import io.github.danielosipov.anatomica.api.decay.FreshnessApi;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureEvent;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.RunningProcedure;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.content.AnatomicaContent;
import io.github.danielosipov.anatomica.internal.decay.FreshnessCodecs;
import io.github.danielosipov.anatomica.internal.procedure.ProcedureLifecycleEvents;
import io.github.danielosipov.anatomica.internal.procedure.ProcedureServiceImpl;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * M2b: procedure auto-abort wiring and the freshness component/lazy conversion hooks.
 */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LifecycleAndDecayGameTests {
    /** A server stop aborts every procedure, also those of tests that run at the same time. */
    private static final String SERVER_STOP = "server_stop";

    private static final Map<UUID, List<ProcedureEvent.Abort.Reason>> ABORTS = new HashMap<>();
    private static final ProcedureItemSink DISCARD = ProcedureItemSink.CONSUME;
    private static final java.util.Set<UUID> THROW_ON_VALIDATE = new java.util.HashSet<>();
    private static final Map<UUID, RunningProcedure> ABORT_ALSO = new HashMap<>();
    private static final java.util.Set<UUID> ABORT_ON_START = new java.util.HashSet<>();

    private LifecycleAndDecayGameTests() {}

    static void registerListeners() {
        NeoForge.EVENT_BUS.addListener((ProcedureEvent.Abort e) -> {
            List<ProcedureEvent.Abort.Reason> log = ABORTS.get(e.procedure().patient().getUUID());
            if (log != null) {
                log.add(e.reason());
            }
            RunningProcedure chained = ABORT_ALSO.remove(e.procedure().patient().getUUID());
            if (chained != null) {
                chained.abort();
            }
        });
        NeoForge.EVENT_BUS.addListener((ProcedureEvent.Start e) -> {
            if (ABORT_ON_START.remove(e.procedure().patient().getUUID())) {
                // e.g. a mod whose Start hook kills the patient, which auto-aborts through the death listener
                ProcedureServiceImpl.INSTANCE.runningFor(e.procedure().patient().getUUID()).forEach(RunningProcedure::abort);
            }
        });
        NeoForge.EVENT_BUS.addListener((ProcedureEvent.Validate e) -> {
            if (THROW_ON_VALIDATE.contains(e.procedure().patient().getUUID())) {
                throw new IllegalStateException("validate hook failed");
            }
        });
    }

    private static ServerPlayer enrolled(GameTestHelper helper, String name) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, name);
        ABORTS.put(sp.getUUID(), new ArrayList<>());
        return sp;
    }

    private static RunningProcedure start(ServerPlayer patient, ServerPlayer surgeon) {
        Procedure op = Procedure.builder(patient).surgeon(surgeon).source(ProcedureServiceImpl.CREATIVE_SOURCE)
                .sink(DISCARD).step(ProcedureStep.remove(BodyParts.LEFT_EYE)).build();
        return ProcedureServiceImpl.INSTANCE.start(op, ProcedureServiceImpl.INSTANCE.validate(op).warnings());
    }

    @GameTest(batch = SERVER_STOP, template = "empty", timeoutTicks = 20)
    public static void m2b_logoutAndServerStopAbortOnce(GameTestHelper helper) {
        ServerPlayer patient = enrolled(helper, "M2bPatient");
        ServerPlayer surgeon = enrolled(helper, "M2bSurgeon");

        RunningProcedure bySurgeon = start(patient, surgeon);
        helper.assertTrue(ProcedureServiceImpl.INSTANCE.runningFor(surgeon.getUUID()).equals(List.of(bySurgeon)),
                "Surgeon takes part in the procedure");
        ProcedureLifecycleEvents.onLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(surgeon));
        helper.assertTrue(!bySurgeon.isActive() && !ProcedureServiceImpl.INSTANCE.isLocked(patient.getUUID()),
                "Surgeon logout aborts and unlocks");

        RunningProcedure byPatient = start(patient, surgeon);
        ProcedureLifecycleEvents.onLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(patient));
        helper.assertTrue(!byPatient.isActive(), "Patient logout aborts");

        RunningProcedure onStop = start(patient, surgeon);
        ProcedureLifecycleEvents.onServerStopping(new ServerStoppingEvent(helper.getLevel().getServer()));
        helper.assertTrue(!onStop.isActive() && ProcedureServiceImpl.INSTANCE.runningFor(patient.getUUID()).isEmpty(),
                "Server stop aborts everything");
        onStop.abort();

        List<ProcedureEvent.Abort.Reason> expected = List.of(ProcedureEvent.Abort.Reason.SURGEON_LOGGED_OUT,
                ProcedureEvent.Abort.Reason.PATIENT_LOGGED_OUT, ProcedureEvent.Abort.Reason.SERVER_STOPPING);
        helper.assertTrue(ABORTS.get(patient.getUUID()).equals(expected), "Reasons: " + ABORTS.get(patient.getUUID()));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m2b_freshnessComponentRoundTripsAndRejectsInvalid(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        ItemStack beef = new ItemStack(Items.BEEF, 3);
        FreshnessApi.attach(beef, 100L, false, 1000L);
        FreshnessApi.setDecayRate(beef, 0.25, 1040L);
        Freshness expected = new Freshness(60L, 0.25, 1040L, false);
        helper.assertTrue(FreshnessApi.get(beef).orElseThrow().equals(expected), "Checkpointed: " + FreshnessApi.get(beef));

        ItemStack reloaded = ItemStack.parse(registries, beef.save(registries)).orElseThrow();
        helper.assertTrue(FreshnessApi.get(reloaded).orElseThrow().equals(expected), "Survives save/load");
        var buf = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), registries);
        ItemStack.STREAM_CODEC.encode(buf, beef);
        helper.assertTrue(FreshnessApi.get(ItemStack.STREAM_CODEC.decode(buf)).orElseThrow().equals(expected),
                "Survives network sync");

        CompoundTag bad = new CompoundTag();
        bad.putLong("remaining_ticks", -5L);
        bad.putDouble("decay_rate", 1.0);
        bad.putLong("last_updated", 0L);
        helper.assertTrue(FreshnessCodecs.CODEC.parse(NbtOps.INSTANCE, bad).isError(), "Negative remaining is rejected");
        bad.putLong("remaining_ticks", 5L);
        bad.putDouble("decay_rate", Double.NaN);
        helper.assertTrue(FreshnessCodecs.CODEC.parse(NbtOps.INSTANCE, bad).isError(), "NaN rate is rejected");

        ItemStack vial = new ItemStack(Items.POTION);
        FreshnessApi.attach(vial, 10L, true, 0L);
        helper.assertTrue(FreshnessApi.resolve(vial, 500L) == vial && FreshnessApi.isSpoiled(vial, 500L),
                "stay_spoiled keeps the item but marks it spoiled");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m2b_lazyConversionOnContainerOpenAndInventorySweep(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M2bOpener");
        long now = helper.getLevel().getGameTime();
        var chest = new SimpleContainer(27);
        ItemStack spoiled = new ItemStack(Items.BEEF, 2);
        FreshnessApi.attach(spoiled, 10L, false, now - 500L);
        ItemStack fresh = new ItemStack(Items.BEEF, 1);
        FreshnessApi.attach(fresh, 10_000L, false, now);
        chest.setItem(0, spoiled);
        chest.setItem(1, fresh);
        NeoForge.EVENT_BUS.post(new PlayerContainerEvent.Open(sp, ChestMenu.threeRows(1, sp.getInventory(), chest)));
        helper.assertTrue(chest.getItem(0).is(Items.ROTTEN_FLESH) && chest.getItem(0).getCount() == 2
                        && chest.getItem(0).get(AnatomicaContent.FRESHNESS.get()) == null,
                "Spoiled stack converted in place: " + chest.getItem(0));
        helper.assertTrue(chest.getItem(1).is(Items.BEEF), "Fresh stack untouched");

        int interval = io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime.body().serverDataPack()
                .model(ModelSections.DECAY).sweepIntervalTicks();
        ItemStack carried = new ItemStack(Items.BEEF);
        FreshnessApi.attach(carried, 10L, false, now - 500L);
        sp.getInventory().setItem(5, carried);
        sp.tickCount = interval;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(sp));
        helper.assertTrue(sp.getInventory().getItem(5).is(Items.ROTTEN_FLESH), "Inventory sweep converted the stack");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m2b_removedPatientCannotComplete(GameTestHelper helper) {
        ServerPlayer patient = enrolled(helper, "M2bStalePatient");
        RunningProcedure run = start(patient, patient);
        // Leaving the End replaces the ServerPlayer object; the procedure still holds the removed one.
        patient.remove(net.minecraft.world.entity.Entity.RemovalReason.CHANGED_DIMENSION);
        var result = run.complete();
        helper.assertTrue(!result.isValid() && !run.isActive(), "Completion on a removed patient must abort: "
                + result.messages());
        helper.assertTrue(io.github.danielosipov.anatomica.api.AnatomicaApi.body(patient).orElseThrow()
                .part(BodyParts.LEFT_EYE).orElseThrow().isNatural(), "Nothing committed to the stale entity");
        helper.assertTrue(!ProcedureServiceImpl.INSTANCE.isLocked(patient.getUUID()), "Unlocked");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m2b_throwingRevalidationDoesNotLeaveBodyLocked(GameTestHelper helper) {
        ServerPlayer patient = enrolled(helper, "M2bThrowingHook");
        RunningProcedure run = start(patient, patient);
        THROW_ON_VALIDATE.add(patient.getUUID());
        boolean thrown = false;
        try {
            run.complete();
        } catch (IllegalStateException expected) {
            thrown = true;
        } finally {
            THROW_ON_VALIDATE.remove(patient.getUUID());
        }
        helper.assertTrue(thrown, "The hook's exception propagates");
        helper.assertTrue(!run.isActive() && !ProcedureServiceImpl.INSTANCE.isLocked(patient.getUUID()),
                "A throwing re-validation must end the procedure and unlock the body");
        helper.succeed();
    }

    @GameTest(batch = SERVER_STOP, template = "empty", timeoutTicks = 20)
    public static void m2b_abortListenerAbortingAnotherProcedureDuringStop(GameTestHelper helper) {
        ServerPlayer first = enrolled(helper, "M2bChainA");
        ServerPlayer second = enrolled(helper, "M2bChainB");
        RunningProcedure a = start(first, first);
        RunningProcedure b = start(second, second);
        ABORT_ALSO.put(first.getUUID(), b);
        ProcedureLifecycleEvents.onServerStopping(new ServerStoppingEvent(helper.getLevel().getServer()));
        helper.assertTrue(!a.isActive() && !b.isActive(), "Both aborted without crashing the stop handler");
        helper.succeed();
    }

    @GameTest(batch = SERVER_STOP, template = "empty", timeoutTicks = 20)
    public static void m2b_throwingUnlockStillAbortsEveryProcedure(GameTestHelper helper) {
        ServerPlayer jammed = enrolled(helper, "M2bJammed");
        ServerPlayer other = enrolled(helper, "M2bOther");
        Procedure op = Procedure.builder(jammed).source(new io.github.danielosipov.anatomica.api.procedure.ProcedureItemSource() {
            @Override
            public boolean has(ItemStack expected) {
                return true;
            }

            @Override
            public void take(ItemStack expected) {
            }

            @Override
            public void unlock() {
                throw new IllegalStateException("machine jammed");
            }
        }).sink(DISCARD).step(ProcedureStep.remove(BodyParts.LEFT_EYE)).build();
        RunningProcedure a = ProcedureServiceImpl.INSTANCE.start(op, ProcedureServiceImpl.INSTANCE.validate(op).warnings());
        RunningProcedure b = start(other, other);
        boolean thrown = false;
        try {
            ProcedureLifecycleEvents.onServerStopping(new ServerStoppingEvent(helper.getLevel().getServer()));
        } catch (IllegalStateException expected) {
            thrown = true;
        }
        helper.assertTrue(thrown, "The unlock failure is still reported");
        helper.assertTrue(!a.isActive() && !b.isActive(), "Every procedure aborted");
        helper.assertTrue(ABORTS.get(jammed.getUUID()).equals(List.of(ProcedureEvent.Abort.Reason.SERVER_STOPPING))
                && ABORTS.get(other.getUUID()).equals(List.of(ProcedureEvent.Abort.Reason.SERVER_STOPPING)),
                "Abort events fired for both: " + ABORTS.get(jammed.getUUID()) + " " + ABORTS.get(other.getUUID()));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m2b_decayResultAirOrUnstackableIsSafe(GameTestHelper helper) {
        var service = io.github.danielosipov.anatomica.internal.decay.FreshnessServiceImpl.INSTANCE;
        ItemStack beef = new ItemStack(Items.BEEF, 3);
        ItemStack kept = service.convert(beef, io.github.danielosipov.anatomica.core.AnatomicaId.of("minecraft", "air"));
        helper.assertTrue(kept == beef, "Air as decay_result must not delete the stack: " + kept);
        ItemStack potions = service.convert(beef, io.github.danielosipov.anatomica.core.AnatomicaId.of("minecraft", "potion"));
        helper.assertTrue(potions.getCount() <= potions.getMaxStackSize(),
                "Converted stack must not exceed its max stack size: " + potions.getCount());
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m2b_abortDuringStartNeverLocksTheSource(GameTestHelper helper) {
        ServerPlayer patient = enrolled(helper, "M2bAbortOnStart");
        boolean[] locked = {false};
        Procedure op = Procedure.builder(patient).source(new io.github.danielosipov.anatomica.api.procedure.ProcedureItemSource() {
            @Override
            public boolean has(ItemStack expected) {
                return true;
            }

            @Override
            public void take(ItemStack expected) {
            }

            @Override
            public void lock() {
                locked[0] = true;
            }

            @Override
            public void unlock() {
                locked[0] = false;
            }
        }).sink(DISCARD).step(ProcedureStep.remove(BodyParts.LEFT_EYE)).build();
        ABORT_ON_START.add(patient.getUUID());
        boolean rejected = false;
        try {
            ProcedureServiceImpl.INSTANCE.start(op, ProcedureServiceImpl.INSTANCE.validate(op).warnings());
        } catch (io.github.danielosipov.anatomica.api.procedure.ProcedureRejectedException expected) {
            rejected = true;
        }
        helper.assertTrue(rejected, "A procedure aborted during Start must not be handed out as started");
        helper.assertTrue(!locked[0], "The source must not stay locked by an aborted procedure");
        helper.assertTrue(!ProcedureServiceImpl.INSTANCE.isLocked(patient.getUUID()), "Body unlocked");
        helper.succeed();
    }
}
