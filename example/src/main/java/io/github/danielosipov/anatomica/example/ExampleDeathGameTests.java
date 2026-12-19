package io.github.danielosipov.anatomica.example;

import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.BENCH;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.patient;
import static io.github.danielosipov.anatomica.example.ExampleApiGameTests.runAll;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.corpse.CorpseView;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * M4 API GameTests: body events fire once per change, and an {@code ImplantDeathEvent} partial drop ends up in the
 * corpse (this example pack enables corpses).
 */
@GameTestHolder(AnatomicaExampleMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExampleDeathGameTests {
    private ExampleDeathGameTests() {}

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m4_bodyEventsFireOncePerChange(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM4Events");
        List<String> seen = new ArrayList<>();
        ExampleDeathHandlers.SEEN.put(sp.getUUID(), seen);
        try {
            // Mock players never log in, where the baseline is normally taken; the first commit records it.
            helper.assertTrue(runAll(sp, BENCH, new ProcedureStep.AddMarker(
                    ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID, "baseline"), Optional.empty(), ""))
                    .isValid(), "Baseline");
            helper.assertTrue(seen.isEmpty(), "A marker changes no function or deficit: " + seen);
            helper.assertTrue(runAll(sp, BENCH, ProcedureStep.remove(BodyParts.LEFT_EYE)).isValid(), "Left eye out");
            helper.assertTrue(seen.equals(List.of("functions +[] -[anatomica:left_sight]",
                    "activated anatomica:left_eye_missing")), "One change, one event each: " + seen);
            seen.clear();
            helper.assertTrue(runAll(sp, BENCH, ProcedureStep.remove(BodyParts.RIGHT_EYE)).isValid(), "Right eye out");
            helper.assertTrue(seen.equals(List.of("functions +[] -[anatomica:right_sight]",
                    "deactivated anatomica:left_eye_missing", "activated anatomica:both_eyes_missing")),
                    "A replacing rule deactivates the one it replaces: " + seen);
        } finally {
            ExampleDeathHandlers.SEEN.remove(sp.getUUID());
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m4_ripeHeartSeedDropsIntoTheCorpse(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM4Seed");
        sp.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.addExtension(
                AnatomicaApi.items().createImplant(ExampleDeathHandlers.SECONDARY_HEART),
                new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a"))).isValid(), "Heart installs");
        UUID heart = AnatomicaApi.body(sp).orElseThrow().implants().stream()
                .filter(i -> i.implantId().equals(ExampleDeathHandlers.SECONDARY_HEART))
                .map(ImplantInstance::instanceId).findFirst().orElseThrow();
        AnatomicaApi.runtime().setMaturation(sp, heart, "seed", 24000L);

        sp.hurt(sp.damageSources().genericKill(), Float.MAX_VALUE);
        helper.assertTrue(sp.isDeadOrDying(), "Dead");

        List<Entity> corpses = helper.getLevel().getEntities((Entity) null, new AABB(sp.blockPosition()).inflate(2.0),
                e -> AnatomicaApi.corpses().find(e).isPresent());
        helper.assertTrue(corpses.size() == 1, "One corpse, got " + corpses.size());
        CorpseView corpse = AnatomicaApi.corpses().find(corpses.getFirst()).orElseThrow();
        helper.assertTrue(corpse.items().stream().anyMatch(stack -> AnatomicaApi.items().implantId(stack)
                .filter(ExampleDeathHandlers.HEART_SEED::equals).isPresent()), "Seed in the corpse: " + corpse.items());
        BodyView body = AnatomicaApi.body(corpse.entity()).orElseThrow();
        helper.assertTrue(body.implants().stream().anyMatch(i -> i.instanceId().equals(heart)),
                "The heart itself follows its routing into the corpse");
        helper.assertTrue(body.maturation(heart).get("seed").elapsedTicks() == 0L, "Maturation restarted");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void example_m5_corpseShowsTheVisibleImplantsItKeeps(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "ExM5Corpse");
        sp.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        helper.assertTrue(runAll(sp, BENCH, ProcedureStep.replace(
                AnatomicaApi.items().createImplant(ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID,
                        "cyber_arm")), BodyParts.RIGHT_ARM)).isValid(), "Cyber arm installs");

        sp.hurt(sp.damageSources().genericKill(), Float.MAX_VALUE);
        helper.assertTrue(sp.isDeadOrDying(), "Dead");

        List<Entity> corpses = helper.getLevel().getEntities((Entity) null, new AABB(sp.blockPosition()).inflate(2.0),
                e -> AnatomicaApi.corpses().find(e).isPresent());
        helper.assertTrue(corpses.size() == 1, "One corpse, got " + corpses.size());
        BodyView body = AnatomicaApi.body(corpses.getFirst()).orElseThrow();
        helper.assertTrue(body.visibleImplants().stream().anyMatch(v -> v.hostPartId().equals(BodyParts.RIGHT_ARM)
                        && v.implantId().getPath().equals("cyber_arm")),
                "The corpse renders the cyber arm it holds: " + body.visibleImplants());
        helper.succeed();
    }
}
