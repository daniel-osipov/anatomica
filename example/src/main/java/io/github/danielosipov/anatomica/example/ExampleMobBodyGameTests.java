package io.github.danielosipov.anatomica.example;

import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.ex;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.mob.MobBodyService;
import io.github.danielosipov.anatomica.api.mob.MobLoadout;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** M10a API GameTests: mob bodies through the API alone. */
@GameTestHolder(AnatomicaExampleMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExampleMobBodyGameTests {
    private static final MobLoadout CYBORG = MobLoadout.builder()
            .missing(BodyParts.LEFT_EYE)
            .implant(MobLoadout.Implant.of(ExampleMobBodies.CYBER_ARM).onto(BodyParts.RIGHT_ARM))
            .implant(MobLoadout.Implant.of(ex("battery")).withVariant("scavenged")
                    .into(new SlotAddress.PartSlot(BodyParts.TORSO, "bay_b")))
            .build();

    private ExampleMobBodyGameTests() {}

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m10_assignAndClear(GameTestHelper helper) {
        MobBodyService bodies = AnatomicaApi.mobBodies();
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 1, 2);
        helper.assertTrue(AnatomicaApi.body(zombie).isEmpty(), "No body by default");
        helper.assertTrue(bodies.assign(zombie, CYBORG), "Assigned");
        BodyView body = AnatomicaApi.body(zombie).orElseThrow();
        helper.assertTrue(body.part(BodyParts.RIGHT_ARM).orElseThrow().isReplaced()
                && body.part(BodyParts.LEFT_EYE).orElseThrow().isMissing(), "Parts: " + body.parts());
        helper.assertTrue(body.implants().size() == 2, "Arm and battery: " + body.implants());

        helper.assertTrue(bodies.clear(zombie) && AnatomicaApi.body(zombie).isEmpty(), "Cleared");
        helper.assertTrue(!bodies.clear(zombie), "Nothing left to clear");
        helper.assertTrue(!bodies.assign(zombie, MobLoadout.empty()), "An empty loadout assigns nothing");
        helper.assertTrue(bodies.assignFrom(zombie, ex("cyber_zombie")), "From a file, whatever its chance");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m10_babiesGetNoCyberArm(GameTestHelper helper) {
        Zombie baby = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 1, 2);
        baby.setBaby(true);
        helper.assertTrue(AnatomicaApi.mobBodies().assign(baby, CYBORG), "The rest applies");
        BodyView body = AnatomicaApi.body(baby).orElseThrow();
        helper.assertTrue(body.part(BodyParts.RIGHT_ARM).orElseThrow().isNatural() && body.implants().size() == 1,
                "The listener took the arm out: " + body.implants());
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m10_rejectsOtherMobsAndUnknownLoadouts(GameTestHelper helper) {
        Mob pig = helper.spawnWithNoFreeWill(EntityType.PIG, 2, 1, 2);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 1, 1);
        helper.assertTrue(!AnatomicaApi.mobBodies().supports(pig) && AnatomicaApi.mobBodies().supports(zombie), "Tag");
        assertRejected(helper, () -> AnatomicaApi.mobBodies().assign(pig, CYBORG));
        assertRejected(helper, () -> AnatomicaApi.mobBodies().assignFrom(zombie, ex("no_such_loadout")));
        helper.succeed();
    }

    private static void assertRejected(GameTestHelper helper, Runnable call) {
        try {
            call.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        helper.fail("Expected an IllegalArgumentException");
    }
}
