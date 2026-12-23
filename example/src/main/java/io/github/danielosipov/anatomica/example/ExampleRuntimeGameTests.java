package io.github.danielosipov.anatomica.example;

import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.BENCH;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.ex;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.inventoryHas;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.patient;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.runAll;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.InactiveReasons;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.body.VisibleImplant;
import io.github.danielosipov.anatomica.api.item.ItemService;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.api.runtime.AbilityEvent;
import io.github.danielosipov.anatomica.api.runtime.ActivationResult;
import io.github.danielosipov.anatomica.api.runtime.BindResult;
import io.github.danielosipov.anatomica.api.runtime.Hotkey;
import io.github.danielosipov.anatomica.api.runtime.ImplantInactiveEvent;
import io.github.danielosipov.anatomica.api.runtime.MaturationStageReachedEvent;
import io.github.danielosipov.anatomica.api.runtime.MaturationView;
import io.github.danielosipov.anatomica.api.runtime.ResourceView;
import io.github.danielosipov.anatomica.api.runtime.RuntimeService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * API-only GameTests for M3: effects, disable, resources, overflow tiers, abilities, maturation and custom effect
 * types. Listeners only record patients a test enrolled.
 */
@GameTestHolder(AnatomicaExampleMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExampleRuntimeGameTests {
    private static final ResourceLocation CAPACITY = ex("capacity");
    private static final Map<UUID, List<ImplantInactiveEvent.Cause>> DISABLE_ENDS = new HashMap<>();
    private static final Map<UUID, List<String>> STAGES = new HashMap<>();
    private static final Set<UUID> CANCEL_ABILITIES = new HashSet<>();
    private static final Map<UUID, List<ResourceLocation>> RELEASED = new HashMap<>();

    private ExampleRuntimeGameTests() {}

    static void registerListeners() {
        NeoForge.EVENT_BUS.addListener((ImplantInactiveEvent.End e) -> {
            List<ImplantInactiveEvent.Cause> log = DISABLE_ENDS.get(e.holder().getUUID());
            if (log != null && e.reason().equals(InactiveReasons.DISABLED)) {
                log.add(e.cause());
            }
        });
        NeoForge.EVENT_BUS.addListener((MaturationStageReachedEvent e) -> {
            List<String> log = STAGES.get(e.holder().getUUID());
            if (log != null) {
                log.add(e.counter() + ":" + e.stage());
            }
        });
        NeoForge.EVENT_BUS.addListener((AbilityEvent.Released e) -> {
            List<ResourceLocation> log = RELEASED.get(e.holder().getUUID());
            if (log != null) {
                log.add(e.abilityId());
            }
        });
        NeoForge.EVENT_BUS.addListener((AbilityEvent.Activate e) -> {
            if (CANCEL_ABILITIES.contains(e.holder().getUUID())) {
                e.setCanceled(true);
            }
        });
    }

    private static RuntimeService runtime() {
        return AnatomicaApi.runtime();
    }

    private static ImplantInstance only(ServerPlayer sp, String implant) {
        return AnatomicaApi.body(sp).orElseThrow().implants().stream()
                .filter(i -> i.implantId().equals(ex(implant))).findFirst().orElseThrow();
    }

    private static boolean hasModifier(ServerPlayer sp, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr,
            String path) {
        var instance = sp.getAttribute(attr);
        return instance != null && instance.getModifier(ResourceLocation.fromNamespaceAndPath("anatomica", path)) != null;
    }

    private static ValidationResult install(ServerPlayer sp, String implant, String bay) {
        return runAll(sp, BENCH, ProcedureStep.addExtension(AnatomicaApi.items().createImplant(ex(implant)),
                new SlotAddress.PartSlot(BodyParts.TORSO, bay)));
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m3_attributesFollowInstallDisableAndRemoval(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM3Attr");
        ItemService items = AnatomicaApi.items();
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.replace(items.createImplant(ex("cyber_arm")), BodyParts.LEFT_ARM))
                .isValid(), "Cyber arm installs");
        ImplantInstance arm = only(sp, "cyber_arm");
        String servo = "effect/" + arm.instanceId() + "/servo_strength";
        helper.assertTrue(hasModifier(sp, Attributes.ATTACK_DAMAGE, servo), "Servo strength modifier applied");
        helper.assertTrue(!hasModifier(sp, Attributes.ATTACK_DAMAGE, "effect/" + arm.instanceId() + "/plating"),
                "Unknown external attribute is skipped, never applied");

        helper.assertTrue(runtime().disable(sp, arm.instanceId(), 100), "Disable accepted");
        helper.assertTrue(only(sp, "cyber_arm").inactiveReasons().contains(InactiveReasons.DISABLED) && !only(sp, "cyber_arm").active(), "Arm disabled");
        helper.assertTrue(!hasModifier(sp, Attributes.ATTACK_DAMAGE, servo), "Disabled arm loses its modifier at once");
        helper.assertTrue(runtime().enable(sp, arm.instanceId()), "Enable ends the disable");
        helper.assertTrue(hasModifier(sp, Attributes.ATTACK_DAMAGE, servo), "Modifier returns on enable");

        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.remove(BodyParts.LEFT_ARM)).isValid(), "Arm removed");
        helper.assertTrue(!hasModifier(sp, Attributes.ATTACK_DAMAGE, servo), "Nothing lingers after removal");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 60)
    public static void example_m3_disableExpiryFiresEndOnce(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM3Expiry");
        DISABLE_ENDS.put(sp.getUUID(), new ArrayList<>());
        helper.assertTrue(install(sp, "battery", "bay_a").isValid(), "Battery installs");
        UUID battery = only(sp, "battery").instanceId();
        helper.assertTrue(runtime().disable(sp, battery, 2), "Disable for 2 ticks");
        helper.runAfterDelay(5, () -> {
            sp.doTick();
            sp.doTick();
            helper.assertTrue(!only(sp, "battery").inactive(), "Disable expired");
            helper.assertTrue(DISABLE_ENDS.remove(sp.getUUID()).equals(List.of(ImplantInactiveEvent.Cause.EXPIRED)),
                    "End(EXPIRED) fires exactly once");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m3_depletionListenerShutsDownChip(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM3Drain");
        helper.assertTrue(install(sp, "overclock_chip", "bay_a").isValid(), "Chip installs");
        UUID chip = only(sp, "overclock_chip").instanceId();
        ResourceView.Pool pool = (ResourceView.Pool) AnatomicaApi.body(sp).orElseThrow()
                .resource(AnatomicaExampleMod.ENERGY).orElseThrow();
        helper.assertTrue(pool.netRatePerTick() < 0, "Chip drain outweighs innate regeneration: " + pool);
        helper.assertTrue(hasModifier(sp, Attributes.MOVEMENT_SPEED, "effect/" + chip + "/reflexes"), "Chip modifier on");

        helper.assertTrue(runtime().setResource(sp, AnatomicaExampleMod.ENERGY, 0.0) == 0.0, "Energy emptied");
        helper.assertTrue(only(sp, "overclock_chip").inactive(), "Depletion listener disabled the chip");
        helper.assertTrue(!hasModifier(sp, Attributes.MOVEMENT_SPEED, "effect/" + chip + "/reflexes"), "Chip modifier off");
        boolean rejected = false;
        try {
            runtime().setResource(sp, CAPACITY, 1.0);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        helper.assertTrue(rejected, "Allocations cannot be set; they derive from installed implants");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m3_overflowTiersApplyAndClear(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM3Overflow");
        ItemService items = AnatomicaApi.items();
        String sluggish = "resource/anatomica_example/capacity/strain/sluggish";
        helper.assertTrue(runAll(sp, BENCH,
                ProcedureStep.replace(items.createImplant(ex("cyber_arm")), BodyParts.LEFT_ARM),
                ProcedureStep.addExtension(items.createImplant(ex("battery")), new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a")),
                ProcedureStep.addExtension(items.createImplant(ex("battery")), new SlotAddress.PartSlot(BodyParts.TORSO, "bay_b")))
                .isValid(), "8 capacity fits exactly");
        helper.assertTrue(capacity(sp).tier().isEmpty() && !hasModifier(sp, Attributes.MOVEMENT_SPEED, sluggish),
                "No tier at the limit: " + capacity(sp));

        Procedure blade = Procedure.builder(sp).source(BENCH).sink(ProcedureItemSink.CONSUME)
                .step(ProcedureStep.addExtension(items.createImplant(ex("arm_blade")),
                        new SlotAddress.ImplantSlot(only(sp, "cyber_arm").instanceId(), "forearm"))).build();
        ValidationResult check = AnatomicaApi.procedures().validate(blade);
        helper.assertTrue(check.warnings().stream().anyMatch(m -> m.code().equals("resource_overflow")),
                "Overflow is a warning: " + check.messages());
        helper.assertTrue(AnatomicaApi.procedures().start(blade, check.warnings()).complete().isValid(), "Blade installs");
        helper.assertTrue(capacity(sp).tier().equals(java.util.Optional.of("strain")), "Strain tier: " + capacity(sp));
        helper.assertTrue(hasModifier(sp, Attributes.MOVEMENT_SPEED, sluggish), "Strain modifier applied");

        UUID battery = AnatomicaApi.body(sp).orElseThrow().implants().stream()
                .filter(i -> i.implantId().equals(ex("battery"))).findFirst().orElseThrow().instanceId();
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.removeExtension(battery)).isValid(), "Battery removed");
        helper.assertTrue(capacity(sp).tier().isEmpty() && !hasModifier(sp, Attributes.MOVEMENT_SPEED, sluggish),
                "Tier clears when back within capacity");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m5_onlyImplantsWithAVisualBlockAreVisible(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM5Visible");
        ItemService items = AnatomicaApi.items();
        helper.assertTrue(runAll(sp, BENCH,
                ProcedureStep.replace(items.createImplant(ex("cyber_arm")), BodyParts.LEFT_ARM),
                ProcedureStep.addExtension(items.createImplant(ex("battery")), new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a")))
                .isValid(), "Arm and battery install");
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.addExtension(items.createImplant(ex("arm_blade")),
                new SlotAddress.ImplantSlot(only(sp, "cyber_arm").instanceId(), "forearm"))).isValid(), "Blade installs");

        List<VisibleImplant> visible = AnatomicaApi.body(sp).orElseThrow().visibleImplants();
        helper.assertTrue(visible.equals(List.of(
                new VisibleImplant(ex("cyber_arm"), java.util.Optional.empty(), BodyParts.LEFT_ARM,
                        java.util.Optional.empty(), false),
                new VisibleImplant(ex("arm_blade"), java.util.Optional.empty(), BodyParts.LEFT_ARM,
                        java.util.Optional.of("forearm"), false))),
                "Battery has no visual block and stays private: " + visible);

        helper.assertTrue(runtime().disable(sp, only(sp, "arm_blade").instanceId(), 100), "Blade disabled");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().visibleImplants().get(1).inactive(),
                "Observers see the blade retracted");
        helper.succeed();
    }

    private static ResourceView.Allocation capacity(ServerPlayer sp) {
        return (ResourceView.Allocation) AnatomicaApi.body(sp).orElseThrow().resource(CAPACITY).orElseThrow();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m3_abilityResultsBindingsAndCustomEffectType(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM3Ability");
        helper.assertTrue(install(sp, "battery", "bay_a").isValid(), "Battery installs");
        UUID battery = only(sp, "battery").instanceId();
        ResourceLocation discharge = ex("discharge");

        helper.assertTrue(runtime().setHotkey(sp, battery, discharge, java.util.Optional.of(Hotkey.key('G')))
                == BindResult.NOT_KEYBIND,
                "Double-sneak abilities cannot be bound to keys");
        runtime().setResource(sp, AnatomicaExampleMod.ENERGY, 5.0);
        helper.assertTrue(runtime().activateAbility(sp, battery, discharge) == ActivationResult.INSUFFICIENT_RESOURCES,
                "Discharge costs 10 energy");
        runtime().setResource(sp, AnatomicaExampleMod.ENERGY, 50.0);
        helper.assertTrue(runtime().activateAbility(sp, battery, discharge) == ActivationResult.SUCCESS, "Discharge fires");
        helper.assertTrue(((ResourceView.Pool) AnatomicaApi.body(sp).orElseThrow().resource(AnatomicaExampleMod.ENERGY)
                .orElseThrow()).current() == 40.0, "Discharge spent 10 of 50 energy");
        helper.assertTrue(sp.hasEffect(MobEffects.MOVEMENT_SPEED), "Discharge action applied speed");
        helper.assertTrue(runtime().activateAbility(sp, battery, discharge) == ActivationResult.ON_COOLDOWN, "Cooldown");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().abilities(battery).getFirst().cooldownRemainingTicks() > 0,
                "Cooldown visible via BodyView");

        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.replace(AnatomicaApi.items().createImplant(ex("cyber_arm")),
                BodyParts.RIGHT_ARM)).isValid(), "Cyber arm installs");
        UUID arm = only(sp, "cyber_arm").instanceId();
        ResourceLocation overdrive = ex("overdrive");
        Hotkey key = new Hotkey(Hotkey.Device.MOUSE, 4, true, false, false);
        helper.assertTrue(runtime().setHotkey(sp, arm, overdrive, java.util.Optional.of(key)) == BindResult.OK,
                "Overdrive has a hotkey");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().hotkeys(arm).equals(java.util.Map.of(overdrive, key)),
                "Hotkey visible");

        CANCEL_ABILITIES.add(sp.getUUID());
        ActivationResult cancelled = runtime().activateAbility(sp, arm, overdrive);
        CANCEL_ABILITIES.remove(sp.getUUID());
        helper.assertTrue(cancelled == ActivationResult.CANCELLED, "Listener cancels: " + cancelled);
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().abilities(arm).getFirst().cooldownRemainingTicks() == 0,
                "A cancelled activation starts no cooldown");
        helper.assertTrue(runtime().disable(sp, arm, 50), "Arm disabled");
        helper.assertTrue(runtime().activateAbility(sp, arm, overdrive) == ActivationResult.INACTIVE, "Disabled arm");

        runAll(sp, BENCH, ProcedureStep.remove(BodyParts.RIGHT_ARM));
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().hotkeys(arm).isEmpty(),
                "A removed instance takes its hotkeys along");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_runtime_activatingWithoutAKeyLetsGoAtOnce(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExRelease");
        RELEASED.put(sp.getUUID(), new ArrayList<>());
        runAll(sp, BENCH, ProcedureStep.replace(AnatomicaApi.items().createImplant(ex("cyber_arm")), BodyParts.LEFT_ARM));
        UUID arm = only(sp, "cyber_arm").instanceId();
        helper.assertTrue(runtime().activateAbility(sp, arm, ex("overdrive")) == ActivationResult.SUCCESS, "Overdrive fires");
        helper.assertTrue(RELEASED.get(sp.getUUID()).equals(List.of(ex("overdrive"))), "Released once");
        helper.assertTrue(sp.hasEffect(MobEffects.GLOWING), "on_release ran");
        runtime().activateAbility(sp, arm, ex("overdrive"));
        helper.assertTrue(RELEASED.remove(sp.getUUID()).size() == 1, "On cooldown, so nothing was activated or released");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m3_customEffectTypeAndDepletedChip(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM3Leap");
        helper.assertTrue(install(sp, "overclock_chip", "bay_a").isValid(), "Chip installs");
        UUID chip = only(sp, "overclock_chip").instanceId();
        Vec3 before = sp.getDeltaMovement();
        helper.assertTrue(runtime().activateAbility(sp, chip, ex("leap")) == ActivationResult.SUCCESS, "Leap fires");
        helper.assertTrue(sp.getDeltaMovement().distanceTo(before) > 0.5, "Custom effect type moved the holder");

        helper.assertTrue(runtime().addResource(sp, AnatomicaExampleMod.ENERGY, -100.0) == -16.0,
                "Only the remaining 16 energy (20 - 4) could be removed");
        helper.assertTrue(runtime().activateAbility(sp, chip, ex("leap")) == ActivationResult.INACTIVE,
                "Depletion listener shut the chip down");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m3_maturationStagesExtractAndCooldownCondition(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM3Heart");
        STAGES.put(sp.getUUID(), new ArrayList<>());
        helper.assertTrue(install(sp, "secondary_heart", "bay_a").isValid(), "Heart installs");
        UUID heart = only(sp, "secondary_heart").instanceId();

        Procedure early = Procedure.builder(sp).source(BENCH).sink(AnatomicaApi.procedures().inventorySink(sp))
                .step(ProcedureStep.extract(heart, "seed")).build();
        helper.assertTrue(AnatomicaApi.procedures().validate(early).errors().stream()
                .anyMatch(m -> m.code().equals("maturation_not_ready")), "Unripe seed cannot be extracted");

        runtime().setMaturation(sp, heart, "seed", 24000L);
        runtime().setMaturation(sp, heart, "seed", 24000L);
        helper.assertTrue(STAGES.get(sp.getUUID()).equals(List.of("seed:1", "seed:2", "seed:3")),
                "Each stage fires exactly once: " + STAGES.get(sp.getUUID()));
        MaturationView ripe = AnatomicaApi.body(sp).orElseThrow().maturation(heart).get("seed");
        helper.assertTrue(ripe.matured() && ripe.stage() == 3, "Matured: " + ripe);

        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.extract(heart, "seed")).isValid(), "Extract succeeds");
        helper.assertTrue(inventoryHas(sp, s -> AnatomicaApi.items().implantId(s).equals(java.util.Optional.of(ex("heart_seed")))),
                "Seed lands in the inventory");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().maturation(heart).get("seed").elapsedTicks() == 0,
                "Extraction resets the counter");
        STAGES.remove(sp.getUUID());

        ValidationResult seed = AnatomicaApi.procedures().validate(Procedure.builder(sp).source(BENCH)
                .sink(ProcedureItemSink.CONSUME).step(ProcedureStep.addExtension(
                        AnatomicaApi.items().createImplant(ex("heart_seed")), new SlotAddress.PartSlot(BodyParts.TORSO, "bay_b")))
                .build());
        helper.assertTrue(seed.errors().stream().anyMatch(m -> m.code().equals("condition_failed")
                && m.args().contains("anatomica:cooldown")), "Seed needs rest after a procedure: " + seed.messages());
        helper.succeed();
    }
}
