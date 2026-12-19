package io.github.danielosipov.anatomica.example;

import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.BENCH;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.ex;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.inventoryHas;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.patient;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.runAll;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.item.ItemService;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.runtime.ResourceView;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
}
