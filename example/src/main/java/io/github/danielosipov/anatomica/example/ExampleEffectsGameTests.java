package io.github.danielosipov.anatomica.example;

import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.BENCH;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.ex;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.patient;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.runAll;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.Functions;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.InactiveReasons;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.api.runtime.AbilityEvent;
import io.github.danielosipov.anatomica.api.runtime.ActivationResult;
import io.github.danielosipov.anatomica.api.runtime.ImplantInactiveEvent;
import io.github.danielosipov.anatomica.api.runtime.RuntimeService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** M7 (Effects 2.0) through the public API: lifecycle hooks, inactive reasons, toggles and effect immunity. */
@GameTestHolder(AnatomicaExampleMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExampleEffectsGameTests {
    private static final ResourceLocation LENS = ex("lens");
    private static final Map<UUID, List<String>> EVENTS = new HashMap<>();

    private ExampleEffectsGameTests() {}

    static void registerListeners() {
        NeoForge.EVENT_BUS.addListener((AbilityEvent.Toggled e) -> log(e.holder().getUUID(), "toggled:" + e.on()));
        NeoForge.EVENT_BUS.addListener((ImplantInactiveEvent.End e) ->
                log(e.holder().getUUID(), "end:" + e.reason() + ":" + e.cause() + ":" + e.nowActive()));
    }

    private static void log(UUID holder, String entry) {
        List<String> events = EVENTS.get(holder);
        if (events != null) {
            events.add(entry);
        }
    }

    private static RuntimeService runtime() {
        return AnatomicaApi.runtime();
    }

    private static ValidationResult install(ServerPlayer sp, String implant, String bay) {
        return runAll(sp, BENCH, ProcedureStep.addExtension(AnatomicaApi.items().createImplant(ex(implant)),
                new SlotAddress.PartSlot(BodyParts.TORSO, bay)));
    }

    private static ImplantInstance only(ServerPlayer sp, String implant) {
        return AnatomicaApi.body(sp).orElseThrow().implants().stream()
                .filter(i -> i.implantId().equals(ex(implant))).findFirst().orElseThrow();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m7_onRemoveRunsFunction(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM7Remove");
        helper.assertTrue(install(sp, "reflex_plating", "bay_a").isValid(), "Plating installs");
        helper.assertTrue(!sp.getTags().contains("anatomica_example.plating_removed"), "Not yet removed");
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.removeExtension(only(sp, "reflex_plating").instanceId()))
                .isValid(), "Plating removed");
        helper.assertTrue(sp.getTags().contains("anatomica_example.plating_removed"), "on_remove ran its function");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m7_lensToggleDrainsAndShields(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM7Lens");
        EVENTS.put(sp.getUUID(), new ArrayList<>());
        helper.assertTrue(install(sp, "night_lens", "bay_a").isValid(), "Lens installs");
        UUID lens = only(sp, "night_lens").instanceId();
        helper.assertTrue(runtime().toggleState(sp, lens, LENS).equals(Optional.of(false)), "Starts off");
        helper.assertTrue(!sp.hasEffect(MobEffects.NIGHT_VISION), "Controlled effect off while toggled off");
        helper.assertTrue(sp.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100)), "No immunity while off");
        sp.removeEffect(MobEffects.BLINDNESS);

        helper.assertTrue(runtime().activateAbility(sp, lens, LENS) == ActivationResult.SUCCESS, "Switch on");
        helper.assertTrue(runtime().toggleState(sp, lens, LENS).equals(Optional.of(true)), "Now on");
        helper.assertTrue(sp.hasEffect(MobEffects.NIGHT_VISION), "Controlled effect on");
        helper.assertTrue(!sp.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100)), "effect_immunity blocks");
        helper.assertTrue(runtime().activateAbility(sp, lens, LENS) == ActivationResult.ON_COOLDOWN,
                "Each switch starts the cooldown");

        helper.assertTrue(runtime().setToggle(sp, lens, LENS, false), "API switches off");
        helper.assertTrue(!runtime().setToggle(sp, lens, LENS, false), "No change reports false");
        helper.assertTrue(!sp.hasEffect(MobEffects.NIGHT_VISION), "Controlled effect removed");

        helper.assertTrue(runtime().setToggle(sp, lens, LENS, true), "API switches on");
        runtime().setResource(sp, AnatomicaExampleMod.ENERGY, 0.0);
        helper.assertTrue(runtime().toggleState(sp, lens, LENS).equals(Optional.of(false)),
                "A depleted pool switches its draining toggle off");
        helper.assertTrue(EVENTS.remove(sp.getUUID()).equals(List.of("toggled:true", "toggled:false", "toggled:true",
                "toggled:false")), "Toggled fires on every change");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m7_inactiveReasonsAndLifecycle(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM7Reasons");
        EVENTS.put(sp.getUUID(), new ArrayList<>());
        helper.assertTrue(install(sp, "night_lens", "bay_a").isValid(), "Lens installs");
        UUID lens = only(sp, "night_lens").instanceId();
        ResourceLocation emp = ex("emp");

        helper.assertTrue(runtime().addInactiveReason(sp, lens, emp, OptionalInt.empty()), "Open-ended reason");
        helper.assertTrue(only(sp, "night_lens").inactiveReasons().equals(Set.of(emp)), "Reason stored");
        helper.assertTrue(sp.getTags().contains("anatomica_example.lens_offline"), "on_inactive ran");
        helper.assertTrue(runtime().activateAbility(sp, lens, LENS) == ActivationResult.INACTIVE, "Inactive lens");
        boolean rejected = false;
        try {
            runtime().addInactiveReason(sp, lens, InactiveReasons.UNPOWERED, OptionalInt.empty());
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        helper.assertTrue(rejected, "Library-managed reasons are refused");

        helper.assertTrue(runtime().disable(sp, lens, 100), "Disable stacks as a second reason");
        helper.assertTrue(runtime().removeInactiveReason(sp, lens, emp), "First reason removed");
        helper.assertTrue(sp.getTags().contains("anatomica_example.lens_offline"), "Still inactive: no on_active");
        helper.assertTrue(runtime().enable(sp, lens), "Last reason removed");
        helper.assertTrue(!sp.getTags().contains("anatomica_example.lens_offline"), "on_active ran");
        helper.assertTrue(EVENTS.remove(sp.getUUID()).equals(List.of(
                "end:" + emp + ":REMOVED:false", "end:" + InactiveReasons.DISABLED + ":REMOVED:true")),
                "End fires per reason");
        helper.succeed();
    }

    private static SlotAddress brow(String side) {
        return new SlotAddress.PartSlot(BodyParts.HEAD, side + "_brow");
    }

    /** Whether an Enderman would take {@code sp}'s look for a stare. */
    private static boolean angers(GameTestHelper helper, ServerPlayer sp) {
        EnderMan enderman = helper.spawnWithNoFreeWill(EntityType.ENDERMAN, 2, 1, 2);
        boolean calm = CommonHooks.shouldSuppressEnderManAnger(enderman, sp, ItemStack.EMPTY);
        enderman.discard();
        return !calm;
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_sight_twoCoversBlindWithoutADeficit(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExBlinder");
        helper.assertTrue(angers(helper, sp), "Two healthy eyes stare");
        runAll(sp, BENCH, ProcedureStep.addExtension(AnatomicaApi.items().createImplant(ex("blinder")), brow("left")));
        BodyView one = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(one.isSightCovered(Functions.LEFT_SIGHT) && !one.isSightCovered(Functions.RIGHT_SIGHT),
                "The slot names the side");
        helper.assertTrue(!one.isBlind() && angers(helper, sp), "One eye still stares");

        runAll(sp, BENCH, ProcedureStep.addExtension(AnatomicaApi.items().createImplant(ex("blinder")), brow("right")));
        BodyView two = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(two.isBlind() && !angers(helper, sp), "Nothing is seen, so nothing is stared at");
        helper.assertTrue(two.hasFunction(Functions.LEFT_SIGHT) && two.activeDeficits().isEmpty(), "The eyes are healthy");

        AnatomicaApi.runtime().disable(sp, two.implants().getFirst().instanceId(), 20);
        helper.assertTrue(!AnatomicaApi.body(sp).orElseThrow().isBlind(), "An inactive cover covers nothing");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_sight_missingEyesCountAsCovered(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExEyeless");
        runAll(sp, BENCH, ProcedureStep.remove(BodyParts.LEFT_EYE));
        helper.assertTrue(angers(helper, sp), "One eye is left");
        runAll(sp, BENCH, ProcedureStep.addExtension(AnatomicaApi.items().createImplant(ex("blinder")), brow("right")));
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().isBlind() && !angers(helper, sp), "One missing, one covered");

        ServerPlayer eyeless = patient(helper, "ExNoEyes");
        runAll(eyeless, BENCH, ProcedureStep.remove(BodyParts.LEFT_EYE), ProcedureStep.remove(BodyParts.RIGHT_EYE));
        BodyView body = AnatomicaApi.body(eyeless).orElseThrow();
        helper.assertTrue(body.isBlind() && !body.isSightCovered(Functions.LEFT_SIGHT) && !angers(helper, eyeless),
                "Both missing");
        helper.succeed();
    }
}
