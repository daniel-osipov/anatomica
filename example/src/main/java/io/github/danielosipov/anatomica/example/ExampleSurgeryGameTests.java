package io.github.danielosipov.anatomica.example;

import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.BENCH;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.ex;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.patient;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.runAll;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.procedure.InstantProcedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureCause;
import io.github.danielosipov.anatomica.api.procedure.ProcedureEvent;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.runtime.ActivationResult;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** M8 surgery through the public API: the {@code anatomica:procedure} action and instant procedures with a cause. */
@GameTestHolder(AnatomicaExampleMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExampleSurgeryGameTests {
    /** A cause of our own, next to the built-in ones. */
    private static final ProcedureCause BEAR_TRAP = new ProcedureCause(ex("bear_trap"));
    private static final Map<UUID, ProcedureCause> LAST_CAUSE = new HashMap<>();

    private ExampleSurgeryGameTests() {}

    static void registerListeners() {
        NeoForge.EVENT_BUS.addListener((ProcedureEvent.Complete e) ->
                LAST_CAUSE.computeIfPresent(e.procedure().patient().getUUID(), (id, old) -> e.cause()));
    }

    private static ServerPlayer survivor(GameTestHelper helper, String name) {
        ServerPlayer sp = patient(helper, name);
        sp.setGameMode(GameType.SURVIVAL);
        sp.setPos(helper.absoluteVec(new Vec3(1.5, 2.0, 1.5)));
        LAST_CAUSE.put(sp.getUUID(), ProcedureCause.SURGERY);
        return sp;
    }

    private static boolean onTheGround(ServerPlayer sp, ResourceLocation part) {
        return sp.level().getEntitiesOfClass(ItemEntity.class, sp.getBoundingBox().inflate(1.0)).stream()
                .anyMatch(e -> AnatomicaApi.items().bodyPartId(e.getItem()).equals(Optional.of(part)));
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m8_theEscapeRigCutsAnArmOff(GameTestHelper helper) {
        ServerPlayer sp = survivor(helper, "ExM8Rig");
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.addExtension(AnatomicaApi.items().createImplant(ex("escape_rig")),
                new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a"))).isValid(), "Rig installs");
        UUID rig = AnatomicaApi.body(sp).orElseThrow().implants().getFirst().instanceId();
        helper.assertTrue(AnatomicaApi.runtime().activateAbility(sp, rig, ex("sever_arm")) == ActivationResult.SUCCESS,
                "The ability runs");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().part(BodyParts.LEFT_ARM).orElseThrow().isMissing(),
                "The arm is off");
        helper.assertTrue(onTheGround(sp, BodyParts.LEFT_ARM), "It lies next to its owner");
        helper.assertTrue(LAST_CAUSE.remove(sp.getUUID()).equals(ProcedureCause.EFFECT), "Listeners see why");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m8_aBearTrapTakesALeg(GameTestHelper helper) {
        ServerPlayer sp = survivor(helper, "ExM8Trap");
        InstantProcedure bite = AnatomicaApi.procedures().applyInstant(sp, List.of(ProcedureStep.remove(BodyParts.LEFT_LEG)),
                ProcedureItemSink.dropAt(sp.level(), sp.position()), BEAR_TRAP);
        helper.assertTrue(bite.validation().isValid(), "Valid: " + bite.validation().messages());
        helper.assertTrue(bite.acknowledgeAll().apply().isValid(), "Applied");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().part(BodyParts.LEFT_LEG).orElseThrow().isMissing(), "Leg off");
        helper.assertTrue(onTheGround(sp, BodyParts.LEFT_LEG), "Dropped at the trap");
        helper.assertTrue(LAST_CAUSE.remove(sp.getUUID()).equals(BEAR_TRAP), "Mods define their own causes");
        helper.succeed();
    }
}
