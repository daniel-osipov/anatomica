package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.TestTool.patient;
import static io.github.danielosipov.anatomica.internal.gametest.TestTool.withTool;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureCause;
import io.github.danielosipov.anatomica.api.procedure.ProcedureEvent;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureOutcome;
import io.github.danielosipov.anatomica.api.procedure.ProcedureOutcome.Status;
import io.github.danielosipov.anatomica.api.procedure.ProcedureService;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.RunningProcedure;
import io.github.danielosipov.anatomica.api.procedure.WarningPolicy;
import io.github.danielosipov.anatomica.api.runtime.ActivationResult;
import io.github.danielosipov.anatomica.core.death.OnDeath;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** {@code perform}, completing with a warning policy, and implants that take themselves out (Spec 7.3, 7.7). */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PerformGameTests {
    private static final SlotAddress LEFT_ARM = new SlotAddress.PartTarget(BodyParts.LEFT_ARM);
    private static final SlotAddress BAY_B = new SlotAddress.PartSlot(BodyParts.TORSO, "bay_b");

    private PerformGameTests() {}

    private static ProcedureService procedures() {
        return AnatomicaApi.procedures();
    }

    private static BodyView body(ServerPlayer sp) {
        return AnatomicaApi.body(sp).orElseThrow();
    }

    private static Procedure onSelf(ServerPlayer sp, ProcedureStep step) {
        return procedures().onSelf(sp).step(step).build();
    }

    static <T extends Event> void listening(Class<T> type, Consumer<T> listener, Runnable test) {
        NeoForge.EVENT_BUS.addListener(type, listener);
        try {
            test.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    /** Gives the player a second heart in {@link #BAY_B}. */
    static UUID secondHeart(ServerPlayer sp) {
        procedures().applyInstant(sp, List.of(ProcedureStep.attach(AnatomicaApi.items().createImplant(
                ResourceLocation.fromNamespaceAndPath("anatomica_example", "secondary_heart")), BAY_B)),
                ProcedureItemSink.CONSUME, ProcedureCause.SURGERY).acknowledgeAll().apply();
        return body(sp).implantAt(BAY_B).orElseThrow().instanceId();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void perform_operatesOnOneselfWithTheOwnInventory(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "PerformSelf");
        AtomicInteger validations = new AtomicInteger();
        listening(ProcedureEvent.Validate.class, event -> {
            if (event.procedure().patient() == sp) {
                // A warning that is different every time cannot be acknowledged ahead of time.
                event.addWarning("test:risk_" + validations.incrementAndGet(), Component.literal("Risky"));
            }
        }, () -> {
            ProcedureOutcome off = procedures().perform(onSelf(sp, ProcedureStep.detach(LEFT_ARM)), WarningPolicy.REJECT_FATAL);
            helper.assertTrue(off.applied() && off.problem().isEmpty(), "Applied: " + off);
        });
        helper.assertTrue(validations.get() == 2, "Validated at the start and at the end: " + validations);
        ItemStack arm = AnatomicaApi.items().createBodyPart(BodyParts.LEFT_ARM, PartOrigin.SELF);
        helper.assertTrue(body(sp).isFree(LEFT_ARM), "The arm is off");
        ItemStack carried = sp.getInventory().items.stream().filter(s -> s.is(arm.getItem())).findFirst().orElse(ItemStack.EMPTY);
        helper.assertTrue(!carried.isEmpty(), "and in the inventory");
        helper.assertTrue(procedures().perform(onSelf(sp, ProcedureStep.attach(carried, LEFT_ARM)), WarningPolicy.REJECT_FATAL)
                .applied() && carried.isEmpty() && !body(sp).isFree(LEFT_ARM), "And on again");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void perform_saysWhyNotAndChangesNothing(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "PerformNot");
        Procedure off = onSelf(sp, ProcedureStep.detach(LEFT_ARM));
        Procedure heart = onSelf(sp, ProcedureStep.remove(BodyParts.HEART));

        refused(helper, sp, onSelf(sp, ProcedureStep.install(new ItemStack(Items.STICK),
                BodyParts.LEFT_ARM)), Status.INVALID);
        refused(helper, sp, heart, Status.FATAL);
        RunningProcedure other = procedures().start(off, procedures().validate(off).warnings());
        refused(helper, sp, off, Status.BUSY);
        refused(helper, sp, heart, Status.BUSY);
        helper.assertTrue(other.isActive(), "The other procedure goes on");
        other.abort();
        listening(ProcedureEvent.Start.class, event -> event.setCanceled(event.procedure().patient() == sp),
                () -> refused(helper, sp, off, Status.CANCELLED));

        helper.assertTrue(procedures().perform(heart, WarningPolicy.ACCEPT_ALL).applied(), "Who accepts everything can die");
        helper.succeed();
    }

    private static void refused(GameTestHelper helper, ServerPlayer sp, Procedure procedure, Status status) {
        ProcedureOutcome outcome = procedures().perform(procedure, WarningPolicy.REJECT_FATAL);
        helper.assertTrue(outcome.status() == status && !outcome.applied(), "Expected " + status + ": " + outcome);
        helper.assertTrue(!outcome.problem().orElseThrow().getString().isBlank(), "The player is told why");
        helper.assertTrue(body(sp).isUnmodified() && sp.getInventory().isEmpty(), "Nothing changed");
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void perform_aThrowingStartListenerLeavesTheBodyFree(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "PerformThrow");
        Procedure off = onSelf(sp, ProcedureStep.detach(LEFT_ARM));
        IllegalStateException broken = new IllegalStateException("A broken listener, on purpose");
        listening(ProcedureEvent.Start.class, event -> {
            if (event.procedure() == off) {
                throw broken;
            }
        }, () -> {
            try {
                procedures().perform(off, WarningPolicy.REJECT_FATAL);
                helper.fail("The exception is passed on");
            } catch (IllegalStateException ex) {
                helper.assertTrue(ex == broken, "The listener's own exception: " + ex);
            }
        });
        helper.assertTrue(body(sp).isUnmodified(), "Nothing changed");
        ProcedureOutcome next = procedures().perform(off, WarningPolicy.REJECT_FATAL);
        helper.assertTrue(next.applied(), "The body is free again: " + next);
        helper.succeed();
    }

    /** A heart comes out while a second one beats, which then stops before the last cut. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void perform_aProcedureThatBecameFatalStops(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "PerformLate");
        UUID second = secondHeart(sp);
        Procedure removal = onSelf(sp, ProcedureStep.remove(BodyParts.HEART));
        List<ProcedureEvent.Abort.Reason> aborts = new ArrayList<>();
        listening(ProcedureEvent.Abort.class, event -> {
            if (event.procedure() == removal) {
                aborts.add(event.reason());
            }
        }, () -> {
            helper.assertTrue(!procedures().validate(removal).isFatal(), "Harmless at first");
            RunningProcedure surgery = procedures().start(removal, procedures().validate(removal).warnings());
            helper.assertTrue(surgery.revalidate().isValid() && !surgery.revalidate().isFatal(), "Still harmless");
            AnatomicaApi.runtime().disable(sp, second, 200);
            helper.assertTrue(surgery.revalidate().isFatal() && surgery.isActive(), "Fatal now, but only a warning so far");
            ProcedureOutcome outcome = surgery.complete(WarningPolicy.REJECT_FATAL);
            helper.assertTrue(outcome.status() == Status.FATAL && !surgery.isActive(), "Stopped: " + outcome);
        });
        helper.assertTrue(aborts.equals(List.of(ProcedureEvent.Abort.Reason.REVALIDATION_FAILED)), "Aborted once: " + aborts);
        helper.assertTrue(!body(sp).part(BodyParts.HEART).orElseThrow().isMissing(), "The heart stays");
        RunningProcedure again = procedures().start(removal, procedures().validate(removal).warnings());
        helper.assertTrue(again.complete(WarningPolicy.ACCEPT_ALL).applied(), "The body is free, and death can be accepted");
        helper.succeed();
    }

    /** Machines operate through fake players, which have no connection that could be synced. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void perform_worksOnFakePlayers(GameTestHelper helper) {
        ServerPlayer machine = FakePlayerFactory.getMinecraft(helper.getLevel());
        try {
            helper.assertTrue(procedures().perform(onSelf(machine, ProcedureStep.detach(LEFT_ARM)), WarningPolicy.REJECT_FATAL)
                    .applied() && body(machine).isFree(LEFT_ARM), "The arm is off");
        } finally {
            machine.getInventory().clearContent();
            machine.removeData(BodyAttachments.BODY);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void perform_anImplantTakesItselfOutOfAnySlot(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "PerformEject");
        withTool(sp, OnDeath.DEFAULT, """
                {"eject":{"type":"anatomica:active_ability","cooldown":100,"actions":{"out":{"type":"anatomica:procedure",
                   "steps":[{"type":"remove_extension","slot":"self"}],"sink":"inventory"}}},
                 "hop":{"type":"anatomica:on_jump","actions":{"out":{"type":"anatomica:procedure",
                   "steps":[{"type":"remove_extension","slot":"self"}],"sink":"inventory"}}}}""", () -> {
            ResourceLocation eject = ResourceLocation.fromNamespaceAndPath("anatomica_test", "eject");
            ActivationResult first = AnatomicaApi.runtime().activateAbility(sp,
                    body(sp).implants().getFirst().instanceId(), eject);
            helper.assertTrue(first == ActivationResult.SUCCESS && body(sp).implants().isEmpty(), "Out of bay_a: " + first);
            ItemStack tool = sp.getInventory().items.getFirst();
            helper.assertTrue(procedures().perform(onSelf(sp, ProcedureStep.attach(tool, BAY_B)), WarningPolicy.REJECT_FATAL)
                    .applied(), "Into bay_b");
            ActivationResult again = AnatomicaApi.runtime().activateAbility(sp,
                    body(sp).implants().getFirst().instanceId(), eject);
            helper.assertTrue(again == ActivationResult.ON_COOLDOWN, "The cooldown went along: " + again);
            NeoForge.EVENT_BUS.post(new LivingEvent.LivingJumpEvent(sp));
            helper.assertTrue(body(sp).implants().isEmpty() && !sp.getInventory().isEmpty(), "Out of bay_b");
        });
        helper.succeed();
    }
}
