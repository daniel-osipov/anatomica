package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.PerformGameTests.listening;
import static io.github.danielosipov.anatomica.internal.gametest.PerformGameTests.secondHeart;
import static io.github.danielosipov.anatomica.internal.gametest.TestTool.TOOL;
import static io.github.danielosipov.anatomica.internal.gametest.TestTool.patient;
import static io.github.danielosipov.anatomica.internal.gametest.TestTool.withTool;

import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.death.ImplantDeathEvent;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureCause;
import io.github.danielosipov.anatomica.api.procedure.ProcedureEvent;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureRejectedException;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.RunningProcedure;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import io.github.danielosipov.anatomica.core.death.DeathRouting;
import io.github.danielosipov.anatomica.core.death.OnDeath;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.procedure.ProcedureServiceImpl;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.commands.CommandSource;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** M8: instant procedures, their cause, the {@code anatomica:procedure} action and drop chances (Spec 7.7, 16.1). */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class M8ProcedureGameTests {
    private static final AnatomicaId SCAR = AnatomicaId.of("anatomica_test", "scar");
    private static final String ADD_SCAR = "\"type\":\"anatomica:procedure\",\"steps\":[{\"type\":\"add_marker\","
            + "\"marker\":\"anatomica_test:scar\"}]";
    private static final Map<UUID, List<String>> LOG = new HashMap<>();

    private M8ProcedureGameTests() {}

    static void registerListeners() {
        NeoForge.EVENT_BUS.addListener((ProcedureEvent.Validate e) -> log(e, "validate"));
        NeoForge.EVENT_BUS.addListener((ProcedureEvent.Start e) -> log(e, "start"));
        NeoForge.EVENT_BUS.addListener((ProcedureEvent.Complete e) -> log(e, "complete"));
        NeoForge.EVENT_BUS.addListener((ImplantDeathEvent e) -> {
            List<String> log = LOG.get(e.holder().getUUID());
            if (log != null) {
                log.add("death " + e.routing());
            }
        });
    }

    private static void log(ProcedureEvent event, String name) {
        List<String> log = LOG.get(event.procedure().patient().getUUID());
        if (log != null) {
            log.add(name + " " + event.cause().id());
        }
    }

    private static List<String> watch(ServerPlayer sp) {
        List<String> log = new ArrayList<>();
        LOG.put(sp.getUUID(), log);
        return log;
    }

    private static void jump(ServerPlayer sp) {
        NeoForge.EVENT_BUS.post(new LivingEvent.LivingJumpEvent(sp));
    }

    private static boolean scarred(ServerPlayer sp) {
        return sp.getData(BodyAttachments.BODY).markers().containsKey(SCAR);
    }

    private static BodyView body(ServerPlayer sp) {
        return AnatomicaApi.body(sp).orElseThrow();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_aHookOperatesAndHooksOfRemovedImplantsStop(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M8Hook");
        withTool(sp, OnDeath.DEFAULT, """
                {"a":{"type":"anatomica:on_jump","actions":{"op":{"type":"anatomica:procedure","sink":"inventory",
                   "steps":[{"type":"remove","part":"anatomica:left_arm"},
                            {"type":"remove_extension","slot":"anatomica:torso#bay_a"}]}}},
                 "b":{"type":"anatomica:on_jump","actions":{"op":{%s}}}}""".formatted(ADD_SCAR), () -> {
            List<String> log = watch(sp);
            jump(sp);
            helper.assertTrue(body(sp).part(BodyParts.LEFT_ARM).orElseThrow().isMissing(), "The arm is gone");
            helper.assertTrue(body(sp).implants().isEmpty(), "So is the implant");
            helper.assertTrue(sp.getInventory().items.stream().filter(s -> !s.isEmpty()).count() == 2,
                    "Both reached the inventory: " + sp.getInventory().items);
            helper.assertTrue(!scarred(sp), "The second hook of the removed implant does not run");
            helper.assertTrue(log.contains("start anatomica:effect") && log.contains("complete anatomica:effect")
                    && log.stream().allMatch(l -> l.endsWith("anatomica:effect")), "Every event has the cause: " + log);
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_fatalSurgeryNeedsAllowFatal(GameTestHelper helper) {
        String removeHeart = """
                {"h":{"type":"anatomica:on_jump","actions":{"op":{"type":"anatomica:procedure","sink":"consume",%s
                   "steps":[{"type":"remove","part":"anatomica:heart"}]}}}}""";
        ServerPlayer safe = patient(helper, "M8Safe");
        withTool(safe, OnDeath.DEFAULT, removeHeart.formatted(""), () -> {
            List<String> log = watch(safe);
            jump(safe);
            helper.assertTrue(body(safe).part(BodyParts.HEART).orElseThrow().isNatural(), "Refused");
            helper.assertTrue(log.equals(List.of("validate anatomica:effect")), "Only validated: " + log);
        });
        ServerPlayer fatal = patient(helper, "M8Fatal");
        withTool(fatal, OnDeath.DEFAULT, removeHeart.formatted("\"allow_fatal\":true,"), () -> {
            jump(fatal);
            helper.assertTrue(body(fatal).part(BodyParts.HEART).orElseThrow().isMissing(), "Explicitly allowed");
        });
        helper.succeed();
    }

    /** The second heart fails after the validation, so that removing the first one has become fatal. */
    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_surgeryThatBecomesFatalIsRefused(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M8Late");
        withTool(sp, OnDeath.DEFAULT, """
                {"h":{"type":"anatomica:on_jump","actions":{"op":{"type":"anatomica:procedure","sink":"consume",
                   "steps":[{"type":"remove","part":"anatomica:heart"}]}}}}""", () -> {
            UUID second = secondHeart(sp);
            List<String> log = watch(sp);
            listening(ProcedureEvent.Start.class, event -> {
                if (event.procedure().patient() == sp) {
                    AnatomicaApi.runtime().disable(sp, second, 200);
                }
            }, () -> jump(sp));
            helper.assertTrue(log.contains("start anatomica:effect"), "Harmless at first, so it starts: " + log);
            helper.assertTrue(body(sp).part(BodyParts.HEART).orElseThrow().isNatural(), "The heart stays");
            helper.assertTrue(!ProcedureServiceImpl.INSTANCE.isLocked(sp.getUUID()), "The body is free");
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_warningsThatDifferEachTimeDoNotStopTheAction(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M8Warned");
        AtomicInteger validations = new AtomicInteger();
        withTool(sp, OnDeath.DEFAULT, "{\"h\":{\"type\":\"anatomica:on_jump\",\"actions\":{\"op\":{" + ADD_SCAR + "}}}}",
                () -> listening(ProcedureEvent.Validate.class, event -> {
                    if (event.procedure().patient() == sp) {
                        event.addWarning("test:risk_" + validations.incrementAndGet(), Component.literal("Risky"));
                    }
                }, () -> jump(sp)));
        helper.assertTrue(validations.get() > 0 && scarred(sp), "Done in spite of " + validations + " warnings");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_aLockedBodyRefusesTheAction(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M8Locked");
        withTool(sp, OnDeath.DEFAULT, "{\"h\":{\"type\":\"anatomica:on_jump\",\"actions\":{\"op\":{" + ADD_SCAR + "}}}}", () -> {
            Procedure op = Procedure.builder(sp).source(AnatomicaApi.procedures().inventorySource(sp))
                    .sink(ProcedureItemSink.CONSUME).step(ProcedureStep.remove(BodyParts.LEFT_ARM)).build();
            RunningProcedure running = AnatomicaApi.procedures().start(op, AnatomicaApi.procedures().validate(op).warnings());
            jump(sp);
            helper.assertTrue(!scarred(sp) && running.isActive(), "Refused while another procedure runs");
            running.abort();
            jump(sp);
            helper.assertTrue(scarred(sp), "It works once the body is free");
        });
        helper.succeed();
    }

    /** Neither a lifecycle hook itself nor a hook it triggers (a wound from {@code on_install}) may operate. */
    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_lifecycleHooksNeverNestProcedures(GameTestHelper helper) {
        ServerPlayer direct = patient(helper, "M8Nested");
        withTool(direct, OnDeath.DEFAULT, "{\"h\":{\"type\":\"anatomica:on_install\",\"actions\":{\"op\":{" + ADD_SCAR + "}}}}",
                () -> helper.assertTrue(!scarred(direct) && body(direct).implants().size() == 1, "on_install is refused"));

        ServerPlayer wounded = patient(helper, "M8Wounded");
        withTool(wounded, OnDeath.DEFAULT, """
                {"cut":{"type":"anatomica:on_install","actions":{"d":{"type":"anatomica:damage","amount":2,
                   "damage_type":"minecraft:generic"}}},
                 "h":{"type":"anatomica:on_damage_taken","actions":{"op":{%s}}}}""".formatted(ADD_SCAR), () -> {
            helper.assertTrue(wounded.getHealth() < wounded.getMaxHealth(), "Installing it hurt");
            helper.assertTrue(!scarred(wounded), "The wound's hook is refused as well");
            wounded.invulnerableTime = 0;
            wounded.hurt(wounded.damageSources().generic(), 1.0F);
            helper.assertTrue(scarred(wounded), "A later wound operates");
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_onDeathActionsRunBeforeRouting(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M8OnDeath");
        withTool(sp, OnDeath.DEFAULT, """
                {"h":{"type":"anatomica:on_death","actions":{"op":{"type":"anatomica:procedure","sink":"consume",
                   "steps":[{"type":"remove_extension","slot":"anatomica:torso#bay_a"}]}}}}""", () -> {
            List<String> log = watch(sp);
            sp.setData(BodyAttachments.DEATH_ROUTED, true); // died before, and another mod revived them
            sp.hurt(sp.damageSources().genericKill(), Float.MAX_VALUE);
            helper.assertTrue(log.contains("complete anatomica:effect"), "on_death operates on the dying holder: " + log);
            helper.assertTrue(log.stream().noneMatch(l -> l.startsWith("death")), "Nothing is left to route: " + log);
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_dropChanceIsRolledBeforeTheEvent(GameTestHelper helper) {
        for (double chance : new double[] {0.0, 1.0}) {
            ServerPlayer sp = patient(helper, "M8Drop" + (int) chance);
            OnDeath.Entry entry = new OnDeath.Entry(DeathRouting.DROP, chance);
            withTool(sp, new OnDeath(entry, entry), "{}", () -> {
                List<String> log = watch(sp);
                sp.hurt(sp.damageSources().genericKill(), Float.MAX_VALUE);
                helper.assertTrue(log.equals(List.of(chance == 0.0 ? "death DESTROY" : "death DROP")),
                        "Chance " + chance + ": " + log);
            });
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_commandsCarryTheirCauseAndDumpTheirConfig(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer sp = patient(helper, "M8Command");
        List<String> log = watch(sp);
        var dispatcher = sp.server.getCommands().getDispatcher();
        var source = sp.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        for (String command : List.of("remove \"anatomica:left_arm\"", "set anatomica:left_arm natural",
                "set anatomica:left_arm missing", "reset")) {
            log.clear();
            helper.assertTrue(dispatcher.execute("anatomica " + command, source) > 0, command);
            helper.assertTrue(log.contains("complete anatomica:command")
                    && log.stream().allMatch(l -> l.endsWith("anatomica:command")), command + ": " + log);
        }
        for (String section : List.of("power", "death")) {
            helper.assertTrue(dispatcher.execute("anatomica data dump " + section, source) > 0, section);
        }
        LOG.remove(sp.getUUID());
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_dumpsShowVariantRemovalsAndTheMaxAttribute(GameTestHelper helper) throws CommandSyntaxException {
        ServerPlayer sp = patient(helper, "M8Dump");
        helper.assertTrue(dump(sp, "resource").contains("max_attribute=anatomica_example:max_energy"), "max_attribute");

        AnatomicaDataPack base = AnatomicaRuntime.body().serverDataPack();
        Map<AnatomicaId, ImplantDefinition> implants = new LinkedHashMap<>(base.implants());
        implants.put(TOOL, ImplantDefinition.builder(TOOL, ImplantKind.EXTENSION)
                .rawJson(JsonParser.parseString("{\"variants\": {\"bare\": {\"tags\": null}}}").getAsJsonObject()).build());
        AnatomicaRuntime.body().setServerDataPack(base.with(DatapackSections.IMPLANTS, implants));
        try {
            String json = dump(sp, "implant " + TOOL);
            helper.assertTrue(json.contains("\"tags\": null"), "A variant's removal is visible: " + json);
        } finally {
            AnatomicaRuntime.body().setServerDataPack(base);
        }
        helper.succeed();
    }

    private static String dump(ServerPlayer sp, String section) throws CommandSyntaxException {
        StringBuilder out = new StringBuilder();
        CommandSource capture = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                out.append(message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        sp.server.getCommands().getDispatcher().execute("anatomica data dump " + section,
                sp.createCommandSourceStack().withPermission(2).withSource(capture));
        return out.toString();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_instantProceduresNeedAcknowledgedWarnings(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M8Instant");
        var op = AnatomicaApi.procedures().applyInstant(sp, List.of(ProcedureStep.remove(BodyParts.HEART)),
                ProcedureItemSink.CONSUME, ProcedureCause.INJURY);
        var fatal = op.validation().warnings().stream().filter(w -> w.code().equals("fatal")).toList();
        helper.assertTrue(fatal.size() == 1, "Removing the heart warns: " + op.validation().messages());
        op.acknowledge(op.validation().warnings().stream().filter(w -> !fatal.contains(w)).toList());
        try {
            op.apply();
            helper.fail("An unacknowledged fatal warning must reject");
        } catch (ProcedureRejectedException expected) {
            helper.assertTrue(body(sp).part(BodyParts.HEART).orElseThrow().isNatural(), "Nothing changed");
        }
        helper.assertTrue(op.acknowledge(fatal).apply().isValid(), "Acknowledged, it applies");
        helper.assertTrue(body(sp).part(BodyParts.HEART).orElseThrow().isMissing(), "The heart is out");
        helper.succeed();
    }
}
