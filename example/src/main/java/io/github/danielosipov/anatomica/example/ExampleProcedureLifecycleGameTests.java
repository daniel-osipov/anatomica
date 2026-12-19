package io.github.danielosipov.anatomica.example;

import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.BENCH;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.ex;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.inventoryHas;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.patient;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.Functions;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.decay.FreshnessApi;
import io.github.danielosipov.anatomica.api.item.ItemService;
import io.github.danielosipov.anatomica.api.procedure.ComplicationOutcome;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureEvent;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.RunningProcedure;
import io.github.danielosipov.anatomica.api.procedure.TotemMode;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * API-only GameTests for durational procedures, auto-abort, the Totem path, custom step types, and decay (M2b).
 * Listeners act only on patients a test enrolled, so they never touch other procedures.
 */
@GameTestHolder(AnatomicaExampleMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExampleProcedureLifecycleGameTests {
    private static final Map<UUID, List<ProcedureEvent.Abort.Reason>> ABORTS = new HashMap<>();
    private static final Map<UUID, TotemMode> TOTEM_MODES = new HashMap<>();
    private static final Set<UUID> CANCEL_PROGRESS = new HashSet<>();
    private static final Set<UUID> PREVENT_RISK = new HashSet<>();

    private ExampleProcedureLifecycleGameTests() {}

    static void registerListeners() {
        NeoForge.EVENT_BUS.addListener((ProcedureEvent.Abort e) -> {
            List<ProcedureEvent.Abort.Reason> log = ABORTS.get(e.procedure().patient().getUUID());
            if (log != null) {
                log.add(e.reason());
            }
        });
        NeoForge.EVENT_BUS.addListener((ProcedureEvent.Totem e) -> {
            TotemMode mode = TOTEM_MODES.get(e.procedure().patient().getUUID());
            if (mode != null) {
                e.setMode(mode);
            }
        });
        NeoForge.EVENT_BUS.addListener((ProcedureEvent.Progress e) ->
                e.setCanceled(CANCEL_PROGRESS.contains(e.procedure().patient().getUUID())));
        NeoForge.EVENT_BUS.addListener((ProcedureEvent.Risk e) ->
                e.setCanceled(PREVENT_RISK.contains(e.procedure().patient().getUUID())));
    }

    private static ServerPlayer enrolled(GameTestHelper helper, String name, boolean holdsTotem) {
        ServerPlayer sp = patient(helper, name);
        sp.setGameMode(GameType.SURVIVAL);
        if (holdsTotem) {
            sp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        }
        ABORTS.put(sp.getUUID(), new ArrayList<>());
        return sp;
    }

    private static RunningProcedure startRemoval(ServerPlayer sp, ResourceLocation part) {
        Procedure op = Procedure.builder(sp).source(BENCH).sink(AnatomicaApi.procedures().inventorySink(sp))
                .step(ProcedureStep.remove(part)).build();
        return AnatomicaApi.procedures().start(op, AnatomicaApi.procedures().validate(op).warnings());
    }

    private static boolean locked(ServerPlayer sp) {
        Procedure probe = Procedure.builder(sp).source(BENCH).sink(ProcedureItemSink.CONSUME)
                .step(new ProcedureStep.AddMarker(ex("probe"), Optional.empty(), "")).build();
        return AnatomicaApi.procedures().validate(probe).errors().stream().anyMatch(m -> m.code().equals("body_locked"));
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_durationalProcedureProgressLockAndFreshPart(GameTestHelper helper) {
        ServerPlayer sp = enrolled(helper, "ExDurational", false);
        RunningProcedure run = startRemoval(sp, BodyParts.LEFT_ARM);
        helper.assertTrue(run.progress(0.5F) && run.isActive(), "Progress keeps the procedure running");
        helper.assertTrue(locked(sp), "Body is locked while the procedure runs");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().part(BodyParts.LEFT_ARM).orElseThrow().isNatural(),
                "Anatomy unchanged until completion");
        helper.assertTrue(run.complete().isValid() && !run.isActive(), "Completes");
        helper.assertTrue(!locked(sp), "Unlocked after completion");

        long now = sp.level().getGameTime();
        ItemService items = AnatomicaApi.items();
        helper.assertTrue(inventoryHas(sp, s -> items.bodyPartId(s).filter(BodyParts.LEFT_ARM::equals).isPresent()
                        && FreshnessApi.remaining(s, now).filter(left -> left > 0L).isPresent()),
                "Removed natural arm decays (freshness attached)");

        ServerPlayer cancelled = enrolled(helper, "ExCancelled", false);
        CANCEL_PROGRESS.add(cancelled.getUUID());
        RunningProcedure cancelRun = startRemoval(cancelled, BodyParts.LEFT_EYE);
        helper.assertTrue(!cancelRun.progress(0.25F) && !cancelRun.isActive(), "Cancelled progress aborts");
        helper.assertTrue(ABORTS.get(cancelled.getUUID()).equals(List.of(ProcedureEvent.Abort.Reason.CANCELLED)),
                "Abort reason CANCELLED: " + ABORTS.get(cancelled.getUUID()));
        helper.assertTrue(!locked(cancelled), "Cancelled procedure unlocks");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_lethalComplicationWithoutTotemAbortsOnce(GameTestHelper helper) {
        ServerPlayer sp = enrolled(helper, "ExNoTotem", false);
        RunningProcedure run = startRemoval(sp, BodyParts.LEFT_EYE);
        helper.assertTrue(run.lethalComplication() == ComplicationOutcome.DIED, "Patient dies");
        helper.assertTrue(sp.isDeadOrDying() && !run.isActive(), "Dead and aborted");
        run.abort();
        helper.assertTrue(ABORTS.get(sp.getUUID()).equals(List.of(ProcedureEvent.Abort.Reason.PATIENT_DIED)),
                "Aborted exactly once with PATIENT_DIED: " + ABORTS.get(sp.getUUID()));
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().part(BodyParts.LEFT_EYE).orElseThrow().isNatural(),
                "Aborted procedure changed nothing");

        ServerPlayer lucky = enrolled(helper, "ExLucky", false);
        PREVENT_RISK.add(lucky.getUUID());
        RunningProcedure luckyRun = startRemoval(lucky, BodyParts.LEFT_EYE);
        helper.assertTrue(luckyRun.lethalComplication() == ComplicationOutcome.PREVENTED && lucky.isAlive()
                && luckyRun.isActive(), "Risk listener prevents the complication");
        luckyRun.abort();

        ServerPlayer creative = enrolled(helper, "ExCreative", false);
        creative.setGameMode(GameType.CREATIVE);
        RunningProcedure creativeRun = startRemoval(creative, BodyParts.LEFT_EYE);
        helper.assertTrue(creativeRun.lethalComplication() == ComplicationOutcome.SPARED && creative.isAlive()
                && creativeRun.isActive(), "Invulnerable patients are spared and keep the procedure");
        creativeRun.abort();
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_totemModesDecideTheProcedure(GameTestHelper helper) {
        for (TotemMode mode : TotemMode.values()) {
            ServerPlayer sp = enrolled(helper, "ExTotem" + mode.ordinal(), true);
            TOTEM_MODES.put(sp.getUUID(), mode);
            Procedure op = Procedure.builder(sp).source(BENCH).sink(ProcedureItemSink.CONSUME)
                    .step(ProcedureStep.remove(BodyParts.LEFT_EYE)).build();
            ValidationResult check = AnatomicaApi.procedures().validate(op);
            helper.assertTrue(check.totem().filter(t -> t.available() && t.mode() == mode).isPresent(),
                    mode + ": validation reports the held Totem and its mode: " + check.totem());
            RunningProcedure run = AnatomicaApi.procedures().start(op, check.warnings());
            ComplicationOutcome outcome = run.lethalComplication();
            boolean eyeMissing = AnatomicaApi.body(sp).orElseThrow().part(BodyParts.LEFT_EYE).orElseThrow().isMissing();
            String ctx = mode + " -> " + outcome + " aborts=" + ABORTS.get(sp.getUUID());
            switch (mode) {
                case GUARANTEED_SUCCESS -> helper.assertTrue(outcome == ComplicationOutcome.TOTEM_SUCCESS && sp.isAlive()
                        && !run.isActive() && eyeMissing && ABORTS.get(sp.getUUID()).isEmpty(), ctx);
                case SURVIVE_ONLY -> helper.assertTrue(outcome == ComplicationOutcome.TOTEM_SURVIVED && sp.isAlive()
                        && !run.isActive() && !eyeMissing
                        && ABORTS.get(sp.getUUID()).equals(List.of(ProcedureEvent.Abort.Reason.TOTEM_SURVIVED)), ctx);
                case CUSTOM_HANDLING -> helper.assertTrue(outcome == ComplicationOutcome.TOTEM_CUSTOM && sp.isAlive()
                        && run.isActive() && locked(sp), ctx);
                case NO_EFFECT -> helper.assertTrue(outcome == ComplicationOutcome.DIED && sp.isDeadOrDying()
                        && ABORTS.get(sp.getUUID()).equals(List.of(ProcedureEvent.Abort.Reason.PATIENT_DIED)), ctx);
            }
            if (mode != TotemMode.NO_EFFECT) {
                helper.assertTrue(sp.getMainHandItem().isEmpty(), mode + ": Totem consumed");
            }
            run.abort();
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_spoiledPartIsRejected(GameTestHelper helper) {
        ServerPlayer sp = enrolled(helper, "ExSpoiled", false);
        helper.assertTrue(ExampleApiGameTests.runAll(sp, BENCH, ProcedureStep.remove(BodyParts.RIGHT_ARM)).isValid(),
                "Arm removed");
        long now = sp.level().getGameTime();
        ItemStack arm = AnatomicaApi.items().createBodyPart(BodyParts.RIGHT_ARM, PartOrigin.SELF);
        FreshnessApi.attach(arm, 10L, false, now - 100L);
        helper.assertTrue(FreshnessApi.isSpoiled(arm, now), "Arm spoiled");
        ValidationResult rejected = ExampleApiGameTests.runAll(sp, BENCH, ProcedureStep.install(arm, BodyParts.RIGHT_ARM));
        helper.assertTrue(rejected.errors().stream().anyMatch(m -> m.code().equals("part_spoiled") && m.stepIndex() == 0),
                "Spoiled part rejected: " + rejected.messages());

        FreshnessApi.attach(arm, 1000L, false, now);
        helper.assertTrue(ExampleApiGameTests.runAll(sp, BENCH, ProcedureStep.install(arm, BodyParts.RIGHT_ARM)).isValid(),
                "Fresh part installs");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_customStepExpandsIntoBuiltIns(GameTestHelper helper) {
        ServerPlayer sp = enrolled(helper, "ExSwapHeart", false);
        ItemStack heart = AnatomicaApi.items().createImplant(ex("secondary_heart"));
        JsonObject params = new JsonObject();
        params.addProperty("bay", "bay_a");

        ValidationResult noInput = AnatomicaApi.procedures().validate(Procedure.builder(sp).source(BENCH)
                .sink(ProcedureItemSink.CONSUME).step(ProcedureStep.custom(ex("swap_heart"), params, List.of())).build());
        helper.assertTrue(noInput.errors().stream().anyMatch(m -> m.code().equals(SwapHeartStep.NEEDS_ONE_HEART)
                && m.stepIndex() == 0), "Step type rejects without a heart: " + noInput.messages());

        ValidationResult unknown = AnatomicaApi.procedures().validate(Procedure.builder(sp).source(BENCH)
                .sink(ProcedureItemSink.CONSUME).step(ProcedureStep.custom(ex("no_such_step"), params, List.of())).build());
        helper.assertTrue(unknown.errors().stream().anyMatch(m -> m.code().equals("unknown_step_type")),
                "Unregistered step type is an error: " + unknown.messages());

        ValidationResult swapped = ExampleApiGameTests.runAll(sp, BENCH,
                ProcedureStep.custom(ex("swap_heart"), params, List.of(heart)));
        helper.assertTrue(swapped.isValid(), "Swap succeeds: " + swapped.messages());
        BodyView body = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(body.part(BodyParts.HEART).orElseThrow().isMissing() && body.implants().size() == 1
                && body.hasFunction(Functions.CIRCULATION), "Heart replaced by the secondary heart");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_cryoBoxPausesDecay(GameTestHelper helper) {
        long[] clock = {1000L};
        CryoBox box = new CryoBox(1, 0.0, () -> clock[0]);
        ItemStack heart = AnatomicaApi.items().createImplant(ex("secondary_heart"));
        FreshnessApi.attach(heart, 500L, false, clock[0]);

        clock[0] += 100L;
        box.setItem(0, heart);
        clock[0] += 10_000L;
        helper.assertTrue(FreshnessApi.remaining(box.getItem(0), clock[0]).orElseThrow() == 400L,
                "Decay paused inside: " + FreshnessApi.remaining(box.getItem(0), clock[0]));
        ItemStack out = box.removeItem(0, 1);
        clock[0] += 50L;
        helper.assertTrue(FreshnessApi.remaining(out, clock[0]).orElseThrow() == 350L, "Decay resumes outside");
        clock[0] += 1000L;
        helper.assertTrue(FreshnessApi.isSpoiled(out, clock[0]), "Spoiled eventually");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_customInputCountIsCheckedAgainstTheSource(GameTestHelper helper) {
        ServerPlayer sp = enrolled(helper, "ExTwoHearts", false);
        sp.getInventory().add(AnatomicaApi.items().createImplant(ex("secondary_heart")));
        JsonObject params = new JsonObject();
        params.addProperty("bay", "bay_a");
        ItemStack heart = AnatomicaApi.items().createImplant(ex("secondary_heart"));
        ProcedureStep.Custom step = ProcedureStep.custom(ex("swap_heart"), params, List.of(heart.copyWithCount(2), heart));
        helper.assertTrue(step.inputs().stream().allMatch(s -> s.getCount() == 1), "Each input is one item");
        ValidationResult check = AnatomicaApi.procedures().validate(Procedure.builder(sp)
                .source(AnatomicaApi.procedures().inventorySource(sp)).sink(ProcedureItemSink.CONSUME)
                .step(step).build());
        helper.assertTrue(check.errors().stream().anyMatch(m -> m.code().equals("source_missing_item") && m.stepIndex() == 0),
                "Two inputs need two items in the source: " + check.messages());
        helper.succeed();
    }
}
