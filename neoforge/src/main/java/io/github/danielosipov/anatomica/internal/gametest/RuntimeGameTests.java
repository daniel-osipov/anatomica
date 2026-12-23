package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.AnatomicaGameTests.createConnectedMockServerPlayer;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.InactiveReasons;
import io.github.danielosipov.anatomica.api.runtime.Hotkey;
import io.github.danielosipov.anatomica.api.runtime.ResourceView;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.network.AbilityPayloads;
import io.github.danielosipov.anatomica.internal.runtime.AbilityServerHandler;
import io.github.danielosipov.anatomica.internal.runtime.EffectReconciler;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * M3 runtime GameTests through the library's own entry points: commands, ability packets and the reconciler.
 */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RuntimeGameTests {
    private static final String EXAMPLE = "anatomica_example";

    private RuntimeGameTests() {}

    private static ResourceLocation ex(String path) {
        return ResourceLocation.fromNamespaceAndPath(EXAMPLE, path);
    }

    private static ImplantInstance only(ServerPlayer sp, String implant) {
        return AnatomicaApi.body(sp).orElseThrow().implants().stream()
                .filter(i -> i.implantId().equals(ex(implant))).findFirst().orElseThrow();
    }

    private static boolean fails(CommandDispatcher<CommandSourceStack> dispatcher, String command,
            CommandSourceStack source) {
        try {
            dispatcher.execute(command, source);
            return false;
        } catch (CommandSyntaxException expected) {
            return true;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m3_runtimeCommandsAndInspect(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M3CmdTester");
        CommandSourceStack source = sp.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        var dispatcher = helper.getLevel().getServer().getCommands().getDispatcher();

        helper.assertTrue(dispatcher.execute("anatomica install anatomica_example:battery", source) == 1, "Battery");
        helper.assertTrue(dispatcher.execute("anatomica disable \"anatomica_example:battery\" 100", source) == 1, "Disable");
        helper.assertTrue(only(sp, "battery").inactiveReasons().contains(InactiveReasons.DISABLED), "Battery disabled");
        helper.assertTrue(dispatcher.execute("anatomica enable \"anatomica_example:battery\"", source) == 1, "Enable");
        helper.assertTrue(dispatcher.execute("anatomica enable \"anatomica_example:battery\"", source) == 0,
                "Enabling an enabled instance reports no change");

        helper.assertTrue(dispatcher.execute("anatomica resource anatomica_example:energy set 7", source) == 1, "Set pool");
        ResourceView.Pool pool = (ResourceView.Pool) AnatomicaApi.body(sp).orElseThrow()
                .resource(ex("energy")).orElseThrow();
        helper.assertTrue(pool.current() == 7.0, "Pool set: " + pool);
        helper.assertTrue(fails(dispatcher, "anatomica resource anatomica_example:capacity set 1", source),
                "Allocations cannot be set");
        helper.assertTrue(fails(dispatcher, "anatomica resource anatomica_example:nope set 1", source),
                "Unknown resources are rejected");

        helper.assertTrue(dispatcher.execute("anatomica install anatomica_example:secondary_heart", source) == 1, "Heart");
        helper.assertTrue(dispatcher.execute("anatomica maturation \"anatomica_example:secondary_heart\" set 12000", source) == 1,
                "Maturation set with the only counter");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().maturation(only(sp, "secondary_heart").instanceId())
                .get("seed").stage() == 2, "Stage 2 at 12000 ticks");
        helper.assertTrue(fails(dispatcher, "anatomica maturation \"anatomica_example:battery\" set 5", source),
                "Battery has no maturation counter");

        helper.assertTrue(dispatcher.execute("anatomica install anatomica_example:cyber_arm \"anatomica:left_arm\"", source) == 1,
                "Arm");
        helper.assertTrue(dispatcher.execute(
                "anatomica ability bind ctrl+g \"anatomica:left_arm\" anatomica_example:overdrive", source) == 1, "Bind");
        helper.assertTrue(fails(dispatcher,
                "anatomica ability bind nokey \"anatomica:left_arm\" anatomica_example:overdrive", source), "Unknown key");
        helper.assertTrue(dispatcher.execute(
                "anatomica ability activate \"anatomica:left_arm\" anatomica_example:overdrive", source) == 1, "Activate");
        helper.assertTrue(dispatcher.execute(
                "anatomica ability activate \"anatomica:left_arm\" anatomica_example:overdrive", source) == 0,
                "Second activation is on cooldown");
        helper.assertTrue(dispatcher.execute(
                "anatomica ability unbind \"anatomica:left_arm\" anatomica_example:overdrive", source) == 1, "Unbind");

        helper.assertTrue(dispatcher.execute("anatomica inspect", source) == 1, "Inspect");
        helper.assertTrue(dispatcher.execute("anatomica data dump resource", source) == 1, "Dump resources");
        helper.assertTrue(dispatcher.execute("anatomica data dump runtime", source) == 1, "Dump runtime");
        helper.assertTrue(dispatcher.execute("anatomica data dump abilities", source) == 1, "Dump abilities");
        helper.assertTrue(dispatcher.execute("anatomica data dump view", source) == 1, "Dump view");
        helper.assertTrue(dispatcher.execute("anatomica data dump hud", source) == 1, "Dump HUD");
        helper.assertTrue(dispatcher.execute("anatomica data dump procedure", source) == 1, "M2 dumps still merge");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m3_abilityPacketsRejectAbuse(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M3Abuser");
        CommandSourceStack source = sp.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        var dispatcher = helper.getLevel().getServer().getCommands().getDispatcher();
        dispatcher.execute("anatomica install anatomica_example:cyber_arm \"anatomica:left_arm\"", source);
        UUID arm = only(sp, "cyber_arm").instanceId();

        Optional<String> g = Optional.of("g");

        AbilityServerHandler.onAssignHotkey(sp, UUID.randomUUID(), ex("overdrive"), g);
        AbilityServerHandler.onAssignHotkey(sp, arm, ex("nope"), g);
        AbilityServerHandler.onAssignHotkey(sp, arm, ex("overdrive"), Optional.of("not a key!"));
        AbilityServerHandler.onAssignHotkey(sp, arm, ex("overdrive"), Optional.of("key_341"));
        AbilityServerHandler.onActivate(sp, UUID.randomUUID(), ex("overdrive"), false);
        AbilityServerHandler.onActivate(sp, arm, ex("nope"), false);
        AbilityServerHandler.onTrigger(sp, 99);
        AbilityServerHandler.onTrigger(sp, -5);
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().hotkeys(arm).isEmpty(),
                "Foreign instances, unknown abilities and malformed keys assign nothing");

        AbilityServerHandler.onAssignHotkey(sp, arm, ex("overdrive"), g);
        AbilityServerHandler.onAssignHotkey(sp, arm, ex("overdrive"), Optional.of("h"));
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().hotkeys(arm).equals(Map.of(ex("overdrive"), Hotkey.key('G'))),
                "The second assignment in the same tick is rate-limited");

        sp.setGameMode(GameType.SPECTATOR);
        AbilityServerHandler.onActivate(sp, arm, ex("overdrive"), false);
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().abilities(arm).getFirst().cooldownRemainingTicks() == 0,
                "Spectators cannot activate abilities");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m3_doubleSneakIsDetectedServerSide(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M3Sneaker");
        CommandSourceStack source = sp.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        helper.getLevel().getServer().getCommands().getDispatcher()
                .execute("anatomica install anatomica_example:battery", source);
        UUID battery = only(sp, "battery").instanceId();
        AbilityServerHandler.onTrigger(sp, AbilityPayloads.Trigger.values().length);
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().abilities(battery).getFirst().cooldownRemainingTicks() == 0,
                "A client cannot report a double sneak");

        sp.setShiftKeyDown(true);
        sp.doTick();
        sp.setShiftKeyDown(false);
        sp.doTick();
        sp.setShiftKeyDown(true);
        sp.doTick();
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().abilities(battery).getFirst().cooldownRemainingTicks() > 0,
                "Two shift presses within the window fire the double-sneak ability");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m3_reconcileIsIdempotent(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M3Reconcile");
        CommandSourceStack source = sp.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        helper.getLevel().getServer().getCommands().getDispatcher()
                .execute("anatomica install anatomica_example:cyber_arm \"anatomica:left_arm\"", source);
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID,
                "effect/" + only(sp, "cyber_arm").instanceId() + "/servo_strength");
        AttributeModifier first = sp.getAttribute(Attributes.ATTACK_DAMAGE).getModifier(id);
        helper.assertTrue(first != null, "Servo modifier applied");
        EffectReconciler.reconcile(sp);
        EffectReconciler.reconcile(sp);
        helper.assertTrue(sp.getAttribute(Attributes.ATTACK_DAMAGE).getModifier(id) == first,
                "An unchanged plan leaves the modifier instance untouched");
        helper.assertTrue(sp.getAttribute(Attributes.ATTACK_DAMAGE).getModifiers().stream()
                .filter(m -> m.id().getNamespace().equals(AnatomicaMod.MOD_ID)).count() == 1, "No duplicates");
        helper.succeed();
    }
}
