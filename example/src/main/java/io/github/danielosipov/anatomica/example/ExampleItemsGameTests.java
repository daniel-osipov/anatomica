package io.github.danielosipov.anatomica.example;

import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.BENCH;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.ex;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.inventoryHas;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.patient;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.runAll;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.Functions;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.item.ItemService;
import io.github.danielosipov.anatomica.api.mob.MobLoadout;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.runtime.ResourceView;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** M8 items through the public API: variants, implant tag files and any item as an implant. */
@GameTestHolder(AnatomicaExampleMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExampleItemsGameTests {
    private static final String SCAVENGED = "scavenged";
    private static final ResourceLocation MECHANICAL =
            ResourceLocation.fromNamespaceAndPath("anatomica", "mechanical");

    private ExampleItemsGameTests() {}

    private static ItemService items() {
        return AnatomicaApi.items();
    }

    private static ImplantInstance only(ServerPlayer sp) {
        return AnatomicaApi.body(sp).orElseThrow().implants().getFirst();
    }

    private static double energyMax(ServerPlayer sp) {
        return ((ResourceView.Pool) AnatomicaApi.body(sp).orElseThrow().resource(AnatomicaExampleMod.ENERGY)
                .orElseThrow()).max();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m8_variantSurvivesInstallAndRemoval(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM8Variant");
        double bare = energyMax(sp);
        ItemStack battery = items().createImplant(ex("battery"), SCAVENGED);
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.addExtension(battery,
                new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a"))).isValid(), "Scavenged battery installs");
        helper.assertTrue(only(sp).variant().equals(Optional.of(SCAVENGED)), "The instance knows its variant");
        helper.assertTrue(only(sp).hasTag(ex("scavenged")), "Variant tags apply");
        helper.assertTrue(energyMax(sp) == bare + 10.0, "The variant's smaller max_bonus applies: " + energyMax(sp));

        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.removeExtension(only(sp).instanceId())).isValid(), "Removed");
        helper.assertTrue(inventoryHas(sp, s -> items().implantVariant(s).equals(Optional.of(SCAVENGED))),
                "The variant is on the returned item");

        ItemStack unknown = items().createImplant(ex("battery"), "no_such_variant");
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.addExtension(unknown,
                new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a"))).isValid(), "An unknown variant still installs");
        helper.assertTrue(energyMax(sp) == bare + 30.0, "It behaves like the base definition: " + energyMax(sp));
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m8_tagFilesReachInstances(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM8Tags");
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.addExtension(items().createImplant(ex("battery")),
                new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a"))).isValid(), "Battery installs");
        helper.assertTrue(only(sp).hasTag(MECHANICAL), "tags/anatomica/implant/mechanical.json applies: " + only(sp).tags());
        helper.assertTrue(only(sp).hasTag(ex("mechanical")), "Inline tags stay");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m8_aSpiderEyeIsAnEye(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM8SpiderEye");
        ItemStack eye = new ItemStack(Items.SPIDER_EYE);
        eye.set(DataComponents.CUSTOM_NAME, Component.literal("Boris"));
        helper.assertTrue(items().implantId(eye).equals(Optional.of(ex("spider_eye"))), "Bound through items");
        helper.assertTrue(items().implantId(new ItemStack(Items.APPLE)).isEmpty(), "An apple is no implant");
        ItemStack claimed = new ItemStack(Items.SPIDER_EYE);
        claimed.set(items().implantComponent(), ex("battery"));
        helper.assertTrue(items().implantId(claimed).equals(Optional.of(ex("battery"))), "The component always wins");

        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.replace(eye, BodyParts.LEFT_EYE)).isValid(), "Eye installs");
        helper.assertTrue(sp.hasEffect(MobEffects.NIGHT_VISION), "Its effects apply");
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.remove(BodyParts.LEFT_EYE)).isValid(), "Eye removed");
        helper.assertTrue(inventoryHas(sp, s -> s.is(Items.SPIDER_EYE)
                && s.getHoverName().getString().equals("Boris")), "The same spider eye comes back");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_items_anImplantComesAsItsOwnItem(GameTestHelper helper) {
        ItemStack chip = items().createImplant(ex("guardian_chip"));
        helper.assertTrue(chip.is(ExampleImplantItems.GUARDIAN_CHIP.get()), "\"item\" names it: " + chip);
        helper.assertTrue(items().implantId(chip).equals(Optional.of(ex("guardian_chip"))), "It is the implant");
        for (String own : List.of("cyber_arm", "night_lens")) {
            ItemStack stack = items().createImplant(ex(own));
            helper.assertTrue(BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(ex(own)), "Its own item, not " + stack);
            helper.assertTrue(items().implantId(stack).equals(Optional.of(ex(own))), "It is the implant " + own);
        }
        ItemStack eye = items().createImplant(ex("spider_eye"));
        helper.assertTrue(ItemStack.isSameItemSameComponents(eye, new ItemStack(Items.SPIDER_EYE)),
                "A bound item needs no component, so it stacks with the others: " + eye.getComponentsPatch());
        ItemStack battery = items().createImplant(ex("battery"));
        helper.assertTrue(items().implantId(battery).equals(Optional.of(ex("battery")))
                && !battery.is(chip.getItem()), "Without \"item\" it is the generic one");

        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 1, 2);
        AnatomicaApi.mobBodies().assign(zombie, MobLoadout.builder()
                .implant(MobLoadout.Implant.of(ex("guardian_chip"))).build());
        zombie.hurt(zombie.damageSources().genericKill(), Float.MAX_VALUE);
        helper.assertItemEntityPresent(ExampleImplantItems.GUARDIAN_CHIP.get(), new BlockPos(2, 1, 2), 2.0);
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_items_placesAreWhereAnItemFits(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExPlaces");
        SlotAddress leftArm = new SlotAddress.PartTarget(BodyParts.LEFT_ARM);
        SlotAddress rightArm = new SlotAddress.PartTarget(BodyParts.RIGHT_ARM);
        SlotAddress bayA = new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a");
        SlotAddress bayB = new SlotAddress.PartSlot(BodyParts.TORSO, "bay_b");
        ItemStack arm = items().createImplant(ex("cyber_arm"));
        ItemStack battery = items().createImplant(ex("battery"));
        ItemStack blade = items().createImplant(ex("arm_blade"));
        ItemStack naturalArm = items().createBodyPart(BodyParts.RIGHT_ARM, PartOrigin.SELF);
        BodyView body = AnatomicaApi.body(sp).orElseThrow();

        assertPlaces(helper, body, arm, List.of(leftArm, rightArm));
        assertPlaces(helper, body, naturalArm, List.of(rightArm));
        assertPlaces(helper, body, battery, List.of(bayA, bayB));
        assertPlaces(helper, body, blade, List.of());
        assertPlaces(helper, body, new ItemStack(Items.STICK), List.of());
        assertPlaces(helper, body, items().createImplant(ex("no_such_implant")), List.of());
        helper.assertTrue(!body.isFree(rightArm), "The natural arm is in the way");
        helper.assertTrue(body.isFree(bayA), "An empty bay");
        helper.assertTrue(!body.isFree(new SlotAddress.PartSlot(BodyParts.TORSO, "no_such_bay")), "No such slot");

        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.detach(rightArm)).isValid(), "Cut off");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().isFree(rightArm), "A missing part is a free place");
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.attach(arm, rightArm), ProcedureStep.attach(battery, bayA))
                .isValid(), "Both kinds of address");
        BodyView equipped = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(!equipped.isFree(rightArm) && !equipped.isFree(bayA) && equipped.isFree(bayB), "Taken");
        UUID host = equipped.implantAt(rightArm).orElseThrow().instanceId();
        assertPlaces(helper, equipped, blade, List.of(new SlotAddress.ImplantSlot(host, "forearm"),
                new SlotAddress.ImplantSlot(host, "wrist")));
        assertPlaces(helper, equipped, battery, List.of(bayA, bayB));

        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.detach(bayA), ProcedureStep.detach(rightArm)).isValid(), "Out");
        BodyView bare = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(bare.isFree(bayA) && bare.isFree(rightArm) && bare.implants().isEmpty(), "Free again");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_items_validationNamesLostFunctions(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExLostFunctions");
        ProcedureStep cut = ProcedureStep.remove(BodyParts.RIGHT_ARM);
        Procedure.Builder amputation = Procedure.builder(sp).source(BENCH).sink(ProcedureItemSink.CONSUME).step(cut);
        helper.assertTrue(AnatomicaApi.procedures().validate(amputation.build()).lostFunctions()
                .equals(Set.of(Functions.RIGHT_HAND)), "The hand goes with the arm");
        Procedure swap = amputation.step(ProcedureStep.install(items().createImplant(ex("cyber_arm")), BodyParts.RIGHT_ARM))
                .build();
        helper.assertTrue(AnatomicaApi.procedures().validate(swap).lostFunctions().isEmpty(),
                "The final body counts, and the new arm has a hand");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_items_usingAnImplantAttachesIt(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExAttachOnUse");
        sp.setGameMode(GameType.SURVIVAL);
        sp.getFoodData().setFoodLevel(10);
        SlotAddress leftEye = new SlotAddress.PartTarget(BodyParts.LEFT_EYE);
        SlotAddress rightEye = new SlotAddress.PartTarget(BodyParts.RIGHT_EYE);
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.detach(leftEye), ProcedureStep.detach(rightEye)).isValid(), "Blind");
        sp.getInventory().clearContent();
        sp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SPIDER_EYE, 4));

        sp.setShiftKeyDown(true);
        use(sp);
        helper.assertTrue(isImplant(sp, rightEye) && !isImplant(sp, leftEye), "Sneaking starts at the other end");
        helper.assertTrue(sp.getMainHandItem().getCount() == 3 && !sp.isUsingItem(), "It took one and ate none");
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.detach(rightEye)).isValid(), "Out again");
        sp.setShiftKeyDown(false);
        use(sp);
        helper.assertTrue(isImplant(sp, leftEye) && !isImplant(sp, rightEye), "The first free place is the left eye");
        use(sp);
        helper.assertTrue(isImplant(sp, rightEye), "Then the right one");
        int left = sp.getMainHandItem().getCount();
        use(sp);
        helper.assertTrue(sp.isUsingItem() && sp.getMainHandItem().getCount() == left, "No place left, so it is food");
        sp.stopUsingItem();

        sp.setItemInHand(InteractionHand.MAIN_HAND, items().createImplant(ex("battery")));
        use(sp);
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().implants().size() == 2 && !sp.getMainHandItem().isEmpty(),
                "Without attach_on_use nothing happens, although both bays are free");
        helper.succeed();
    }

    private static void use(ServerPlayer sp) {
        sp.gameMode.useItem(sp, sp.level(), sp.getMainHandItem(), InteractionHand.MAIN_HAND);
    }

    private static boolean isImplant(ServerPlayer sp, SlotAddress address) {
        return AnatomicaApi.body(sp).orElseThrow().implantAt(address).isPresent();
    }

    private static void assertPlaces(GameTestHelper helper, BodyView body, ItemStack stack, List<SlotAddress> expected) {
        List<SlotAddress> places = items().places(body, stack);
        helper.assertTrue(places.equals(expected), stack + " fits " + places + ", expected " + expected);
    }
}
