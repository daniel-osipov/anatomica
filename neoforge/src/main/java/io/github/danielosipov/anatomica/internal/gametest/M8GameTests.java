package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.AnatomicaGameTests.createConnectedMockServerPlayer;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.Functions;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.InactiveReasons;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSource;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.api.runtime.ImplantInactiveEvent;
import io.github.danielosipov.anatomica.api.runtime.ResourceDepletedEvent;
import io.github.danielosipov.anatomica.api.runtime.ResourceView;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeTicker;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** M8: power upkeep, free power and attribute-based max on a live server (Spike 16). */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class M8GameTests {
    private static final ResourceLocation ENERGY = ex("energy");
    private static final ResourceLocation PULSE_HEART = ex("pulse_heart");
    /** base_max 20 and restart_above 0.25 in the example data. */
    private static final double RESTART = 5.0;
    private static final Map<UUID, List<String>> LOG = new HashMap<>();
    private static final ProcedureItemSource BENCH = new ProcedureItemSource() {
        @Override
        public boolean has(ItemStack expected) {
            return true;
        }

        @Override
        public void take(ItemStack expected) {
        }
    };

    private M8GameTests() {}

    static void registerListeners() {
        NeoForge.EVENT_BUS.addListener((ImplantInactiveEvent.Start e) -> {
            log(e.holder().getUUID(), "start " + e.reason().getPath() + " " + e.wasActive());
            if (LOG.containsKey(e.holder().getUUID())) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((ImplantInactiveEvent.End e) ->
                log(e.holder().getUUID(), "end " + e.reason().getPath() + " " + e.cause() + " " + e.nowActive()));
        NeoForge.EVENT_BUS.addListener((ResourceDepletedEvent e) -> log(e.holder().getUUID(), "depleted"));
    }

    private static void log(UUID holder, String entry) {
        List<String> log = LOG.get(holder);
        if (log != null) {
            log.add(entry);
        }
    }

    private static ResourceLocation ex(String path) {
        return ResourceLocation.fromNamespaceAndPath("anatomica_example", path);
    }

    private static ServerPlayer withPulseHeart(GameTestHelper helper, String name) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, name);
        sp.setGameMode(GameType.SURVIVAL);
        Procedure op = Procedure.builder(sp).source(BENCH).sink(stack -> { })
                .step(ProcedureStep.remove(BodyParts.HEART))
                .step(ProcedureStep.install(AnatomicaApi.items().createImplant(PULSE_HEART), BodyParts.HEART)).build();
        ValidationResult check = AnatomicaApi.procedures().validate(op);
        helper.assertTrue(check.isValid() && AnatomicaApi.procedures().start(op, check.warnings()).complete().isValid(),
                "Pulse heart installs: " + check.messages());
        tick(sp);
        return sp;
    }

    private static void tick(ServerPlayer sp) {
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(sp));
    }

    private static ResourceView.Pool energy(ServerPlayer sp) {
        return (ResourceView.Pool) AnatomicaApi.body(sp).orElseThrow().resource(ENERGY).orElseThrow();
    }

    private static boolean unpowered(ServerPlayer sp) {
        ImplantInstance heart = AnatomicaApi.body(sp).orElseThrow().implants().getFirst();
        return heart.inactiveReasons().contains(InactiveReasons.UNPOWERED);
    }

    /** The same player after logging out and in again: a new entity loaded from the saved one. */
    private static ServerPlayer relog(GameTestHelper helper, ServerPlayer sp) {
        RuntimeTicker.onLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(sp));
        CompoundTag saved = sp.saveWithoutId(new CompoundTag());
        ServerPlayer back = createConnectedMockServerPlayer(helper, sp.getGameProfile().getName());
        back.load(saved);
        RuntimeTicker.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(back));
        return back;
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_anUnpoweredHeartCountsAsMissingUntilTheThreshold(GameTestHelper helper) {
        ServerPlayer sp = withPulseHeart(helper, "M8Heart");
        List<String> log = new ArrayList<>();
        LOG.put(sp.getUUID(), log);
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().hasFunction(Functions.CIRCULATION), "It beats while powered");

        AnatomicaApi.runtime().setResource(sp, ENERGY, 0.0);
        helper.assertTrue(unpowered(sp), "An empty pool takes its power at once, although a listener cancels the event");
        helper.assertTrue(log.equals(List.of("depleted", "start unpowered true")), "Events: " + log);
        helper.assertTrue(!AnatomicaApi.body(sp).orElseThrow().hasFunction(Functions.CIRCULATION), "No circulation");
        tick(sp);
        helper.assertTrue(!sp.getData(BodyAttachments.BODY).graceTimers().isEmpty(), "The grace timer runs");

        log.clear();
        AnatomicaApi.runtime().setResource(sp, ENERGY, RESTART - 1.0);
        helper.assertTrue(unpowered(sp) && log.isEmpty(), "Below restart_above it stays off: " + log);
        AnatomicaApi.runtime().setResource(sp, ENERGY, RESTART);
        helper.assertTrue(!unpowered(sp) && log.equals(List.of("end unpowered POWER_RESTORED true")), "Restart: " + log);
        tick(sp);
        helper.assertTrue(sp.getData(BodyAttachments.BODY).graceTimers().isEmpty(), "The grace timer stops");
        LOG.remove(sp.getUUID());
        helper.succeed();
    }

    /** The heart stops in the very tick the pool runs empty, not at the next 20-tick poll. */
    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_powerIsLostExactlyWhenThePoolRunsEmpty(GameTestHelper helper) {
        ServerPlayer sp = withPulseHeart(helper, "M8Exact");
        // Net rate 0.02 - 0.1 = -0.08 per tick: empty after 5 ticks.
        AnatomicaApi.runtime().setResource(sp, ENERGY, 0.4);
        tick(sp);
        helper.runAfterDelay(4, () -> {
            tick(sp);
            helper.assertTrue(!unpowered(sp), "Still running on " + energy(sp).current());
        });
        helper.runAfterDelay(5, () -> {
            tick(sp);
            helper.assertTrue(unpowered(sp), "Empty after 5 ticks");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_relogBelowTheThresholdDoesNotRestart(GameTestHelper helper) {
        ServerPlayer sp = withPulseHeart(helper, "M8Relog");
        AnatomicaApi.runtime().setResource(sp, ENERGY, 0.0);
        AnatomicaApi.runtime().setResource(sp, ENERGY, RESTART - 2.0);
        ServerPlayer back = relog(helper, sp);
        tick(back);
        helper.assertTrue(unpowered(back), "Logging out is no way to restart an implant");
        helper.assertTrue(energy(back).current() >= RESTART - 2.0, "The pool is kept: " + energy(back));
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_creativePowersForFree(GameTestHelper helper) {
        ServerPlayer sp = withPulseHeart(helper, "M8Creative");
        AnatomicaApi.runtime().setResource(sp, ENERGY, 0.0);
        sp.setGameMode(GameType.CREATIVE);
        tick(sp);
        helper.assertTrue(!unpowered(sp), "Nothing is unpowered in Creative");
        helper.assertTrue(energy(sp).netRatePerTick() > 0.0, "Only regeneration: " + energy(sp).netRatePerTick());
        helper.assertTrue(AnatomicaApi.runtime().trySpend(sp, Map.of(ENERGY, 15.0)), "Costs are free");
        AnatomicaApi.runtime().setResource(sp, ENERGY, 10.0);
        helper.runAfterDelay(10, () -> {
            double creative = energy(sp).current();
            helper.assertTrue(creative > 10.0, "The pool regenerated: " + creative);
            sp.setGameMode(GameType.SURVIVAL);
            helper.assertTrue(Math.abs(energy(sp).current() - creative) < 1.0e-9,
                    "Creative time is not charged afterwards: " + energy(sp).current() + " != " + creative);
            tick(sp);
            helper.assertTrue(energy(sp).netRatePerTick() < 0.0 && !unpowered(sp), "Upkeep counts again");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m8_gearRaisesThePoolAndSurvivesARelog(GameTestHelper helper) {
        ServerPlayer sp = withPulseHeart(helper, "M8Gear");
        double bare = energy(sp).max();
        Holder<Attribute> attribute = BuiltInRegistries.ATTRIBUTE.getHolder(ex("max_energy")).orElseThrow();
        ItemStack helmet = new ItemStack(Items.LEATHER_HELMET);
        helmet.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder().add(attribute,
                new AttributeModifier(ex("cell"), 40.0, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.HEAD)
                .build());
        sp.setItemSlot(EquipmentSlot.HEAD, helmet);
        sp.doTick();
        helper.assertTrue(energy(sp).max() == bare + 40.0, "The helmet raises the max: " + energy(sp).max());
        AnatomicaApi.runtime().setResource(sp, ENERGY, bare + 30.0);

        ServerPlayer back = relog(helper, sp);
        helper.assertTrue(energy(back).current() > bare + 25.0, "Login does not clamp: " + energy(back));
        back.doTick();
        helper.assertTrue(energy(back).current() > bare + 25.0, "Nor does the first tick: " + energy(back));

        back.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        back.doTick();
        helper.assertTrue(energy(back).max() == bare && energy(back).current() <= bare, "Taking it off does: " + energy(back));
        helper.succeed();
    }
}
