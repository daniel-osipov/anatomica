package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.AnatomicaGameTests.createConnectedMockServerPlayer;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.notification.Notification;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSource;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.api.runtime.AbilityEvent;
import io.github.danielosipov.anatomica.api.runtime.ActivationResult;
import io.github.danielosipov.anatomica.api.runtime.BindResult;
import io.github.danielosipov.anatomica.api.runtime.Hotkey;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.hud.HudRows;
import io.github.danielosipov.anatomica.core.hud.ResourceHud;
import io.github.danielosipov.anatomica.core.view.ViewPlan;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.network.AbilityPayloads;
import io.github.danielosipov.anatomica.internal.network.AnatomicaNetwork;
import io.github.danielosipov.anatomica.internal.network.BodyStreamCodecs;
import io.github.danielosipov.anatomica.internal.network.NotificationPayload;
import io.github.danielosipov.anatomica.internal.runtime.AbilityServerHandler;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeTicker;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import io.github.danielosipov.anatomica.internal.storage.OwnerResources;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;

/** M9b: hotkeys on instances and items, their packets, HUD rules and zooms on the synced pack (Spike 19). */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class M9bGameTests {
    private static final ResourceLocation OVERDRIVE = ex("overdrive");
    private static final ResourceLocation ZOOM = ex("zoom");
    private static final ResourceLocation ENERGY = ex("energy");
    private static final Hotkey KEY = new Hotkey(Hotkey.Device.KEYBOARD, 'G', true, false, false);
    private static final ProcedureItemSource BENCH = new ProcedureItemSource() {
        @Override
        public boolean has(ItemStack expected) {
            return true;
        }

        @Override
        public void take(ItemStack expected) {
        }
    };

    private M9bGameTests() {}

    private static ResourceLocation ex(String path) {
        return ResourceLocation.fromNamespaceAndPath("anatomica_example", path);
    }

    private static ServerPlayer patient(GameTestHelper helper, String name) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, name);
        sp.setGameMode(GameType.SURVIVAL);
        return sp;
    }

    private static ItemStack implant(String path) {
        return AnatomicaApi.items().createImplant(ex(path));
    }

    private static List<ItemStack> operate(GameTestHelper helper, ServerPlayer patient, ProcedureStep... steps) {
        List<ItemStack> out = new ArrayList<>();
        Procedure.Builder op = Procedure.builder(patient).source(BENCH).sink(out::add);
        for (ProcedureStep step : steps) {
            op.step(step);
        }
        Procedure built = op.build();
        ValidationResult check = AnatomicaApi.procedures().validate(built);
        helper.assertTrue(check.isValid()
                && AnatomicaApi.procedures().start(built, check.warnings()).complete().isValid(), "Operation: " + check.messages());
        return out;
    }

    private static BodyView body(ServerPlayer sp) {
        return AnatomicaApi.body(sp).orElseThrow();
    }

    private static UUID only(ServerPlayer sp, String path) {
        List<ImplantInstance> found = body(sp).implants().stream().filter(i -> i.implantId().equals(ex(path))).toList();
        if (found.size() != 1) {
            throw new IllegalStateException("Expected one " + path + ", found " + found);
        }
        return found.getFirst().instanceId();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m9b_hotkeysTravelWithTheItem(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M9bTraveller");
        operate(helper, sp, ProcedureStep.replace(implant("cyber_arm"), BodyParts.LEFT_ARM));
        UUID arm = only(sp, "cyber_arm");
        helper.assertTrue(AnatomicaApi.runtime().setHotkey(sp, arm, OVERDRIVE, Optional.of(KEY)) == BindResult.OK, "Set");
        helper.assertTrue(AnatomicaApi.runtime().setHotkey(sp, arm, ex("servo_strength"), Optional.of(KEY))
                == BindResult.UNKNOWN_ABILITY, "Only abilities and zooms take hotkeys");

        ItemStack removed = operate(helper, sp, ProcedureStep.remove(BodyParts.LEFT_ARM)).stream()
                .filter(stack -> AnatomicaApi.items().implantId(stack).equals(Optional.of(ex("cyber_arm"))))
                .findFirst().orElseThrow();
        ServerPlayer other = patient(helper, "M9bReceiver");
        operate(helper, other, ProcedureStep.replace(removed, BodyParts.RIGHT_ARM));
        UUID installed = only(other, "cyber_arm");
        helper.assertTrue(body(other).hotkeys(installed).equals(Map.of(OVERDRIVE, KEY)), "The item brings its hotkey");
        helper.assertTrue(AnatomicaApi.runtime().setHotkey(other, installed, OVERDRIVE, Optional.empty()) == BindResult.OK
                && body(other).hotkeys(installed).isEmpty(), "Cleared");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m9b_oldSlotBindingsAreDroppedAndHotkeysAreSaved(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M9bOldSave");
        operate(helper, sp, ProcedureStep.replace(implant("cyber_arm"), BodyParts.LEFT_ARM));
        UUID arm = only(sp, "cyber_arm");
        AnatomicaApi.runtime().setHotkey(sp, arm, OVERDRIVE, Optional.of(KEY));

        CompoundTag saved = sp.saveWithoutId(new CompoundTag());
        CompoundTag stored = saved.getCompound("neoforge:attachments").getCompound("anatomica:body");
        helper.assertTrue(stored.toString().contains("ctrl+g"), "Stored by name: " + stored);
        CompoundTag binding = new CompoundTag();
        binding.putString("instance_id", arm.toString());
        binding.putString("ability_id", OVERDRIVE.toString());
        CompoundTag bindings = new CompoundTag();
        bindings.put("0", binding);
        stored.put("ability_bindings", bindings);

        ServerPlayer loaded = createConnectedMockServerPlayer(helper, "M9bOldSave");
        loaded.load(saved);
        helper.assertTrue(body(loaded).hotkeys(arm).equals(Map.of(OVERDRIVE, KEY)), "Hotkeys survive a relog");
        CompoundTag again = loaded.saveWithoutId(new CompoundTag());
        helper.assertTrue(!again.toString().contains("ability_bindings"), "Slot bindings of older versions are dropped");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m9b_oneKeyTriggersTwoAbilitiesInOneTick(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M9bTwoArms");
        operate(helper, sp, ProcedureStep.replace(implant("cyber_arm"), BodyParts.LEFT_ARM),
                ProcedureStep.replace(implant("cyber_arm"), BodyParts.RIGHT_ARM));
        List<UUID> arms = body(sp).implants().stream().map(ImplantInstance::instanceId).toList();
        for (UUID arm : arms) {
            AbilityServerHandler.onAssignHotkey(sp, arm, OVERDRIVE, Optional.of("g"));
        }
        for (UUID arm : arms) {
            helper.assertTrue(body(sp).hotkeys(arm).equals(Map.of(OVERDRIVE, Hotkey.key('G'))), "Same key on both");
            AbilityServerHandler.onActivate(sp, arm, OVERDRIVE, false);
        }
        for (UUID arm : arms) {
            helper.assertTrue(AnatomicaApi.runtime().activateAbility(sp, arm, OVERDRIVE) == ActivationResult.ON_COOLDOWN,
                    "Both activations passed the rate limit");
        }
        helper.succeed();
    }

    /** Logs every ability {@code sp} lets go of from now on, by instance. */
    private static List<UUID> released(ServerPlayer sp) {
        List<UUID> log = new ArrayList<>();
        UUID player = sp.getUUID();
        NeoForge.EVENT_BUS.addListener((AbilityEvent.Released e) -> {
            if (e.holder().getUUID().equals(player)) {
                log.add(e.instanceId());
            }
        });
        return log;
    }

    private static UUID armOn(GameTestHelper helper, ServerPlayer sp) {
        operate(helper, sp, ProcedureStep.replace(implant("cyber_arm"), BodyParts.LEFT_ARM));
        return only(sp, "cyber_arm");
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m9b_aHeldHotkeyIsReleasedOnce(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M9bHolder");
        UUID arm = armOn(helper, sp);
        List<UUID> released = released(sp);
        AbilityServerHandler.onRelease(sp, OVERDRIVE, Optional.of(arm));
        helper.assertTrue(released.isEmpty(), "Nothing was held yet");
        AbilityServerHandler.onActivate(sp, arm, OVERDRIVE, true);
        RuntimeTicker.onPlayerTickPost(new PlayerTickEvent.Post(sp));
        helper.assertTrue(released.isEmpty() && !sp.hasEffect(MobEffects.GLOWING), "Still held");
        AbilityServerHandler.onRelease(sp, OVERDRIVE, Optional.empty());
        helper.assertTrue(released.isEmpty(), "Another key");
        AbilityServerHandler.onRelease(sp, OVERDRIVE, Optional.of(arm));
        AbilityServerHandler.onRelease(sp, OVERDRIVE, Optional.of(arm));
        helper.assertTrue(released.equals(List.of(arm)) && sp.hasEffect(MobEffects.GLOWING), "Once: " + released);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m9b_whoCannotHoldAnyLongerLetsGo(GameTestHelper helper) {
        Map<String, BiConsumer<ServerPlayer, UUID>> endings = Map.of(
                "M9bRemoved", (sp, arm) -> operate(helper, sp, ProcedureStep.remove(BodyParts.LEFT_ARM)),
                "M9bDisabled", (sp, arm) -> AnatomicaApi.runtime().disable(sp, arm, 50),
                "M9bSpectator", (sp, arm) -> sp.setGameMode(GameType.SPECTATOR),
                "M9bDead", (sp, arm) -> sp.setHealth(0.0F));
        endings.forEach((name, ending) -> {
            ServerPlayer sp = patient(helper, name);
            UUID arm = armOn(helper, sp);
            List<UUID> released = released(sp);
            AbilityServerHandler.onActivate(sp, arm, OVERDRIVE, true);
            ending.accept(sp, arm);
            RuntimeTicker.onPlayerTickPost(new PlayerTickEvent.Post(sp));
            RuntimeTicker.onPlayerTickPost(new PlayerTickEvent.Post(sp));
            AbilityServerHandler.onRelease(sp, OVERDRIVE, Optional.of(arm));
            helper.assertTrue(released.equals(List.of(arm)), name + ": " + released);
            helper.assertTrue(!sp.hasEffect(MobEffects.GLOWING), name + ": no on_release without a working implant");
        });
        ServerPlayer sp = patient(helper, "M9bLeaver");
        UUID arm = armOn(helper, sp);
        List<UUID> released = released(sp);
        AbilityServerHandler.onActivate(sp, arm, OVERDRIVE, true);
        RuntimeTicker.onLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(sp));
        helper.assertTrue(released.equals(List.of(arm)), "Logged out: " + released);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void m9b_aModsKeyActivatesTheFirstImplantThatIsReady(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M9bModKey");
        operate(helper, sp, ProcedureStep.replace(implant("cyber_arm"), BodyParts.LEFT_ARM),
                ProcedureStep.replace(implant("cyber_arm"), BodyParts.RIGHT_ARM));
        List<UUID> arms = body(sp).implants().stream().map(ImplantInstance::instanceId).toList();
        List<UUID> released = released(sp);
        AbilityServerHandler.onActivateKey(sp, ex("nope"));
        AbilityServerHandler.onActivateKey(sp, OVERDRIVE);
        helper.assertTrue(cooldown(sp, arms.get(0)) > 0 && cooldown(sp, arms.get(1)) == 0, "Only the first one");
        AbilityServerHandler.onRelease(sp, OVERDRIVE, Optional.empty());
        helper.assertTrue(released.equals(arms.subList(0, 1)), "The key held the first one: " + released);
        helper.runAfterDelay(20, () -> {
            AbilityServerHandler.onActivateKey(sp, OVERDRIVE);
            helper.assertTrue(cooldown(sp, arms.get(1)) > 0, "The first one cools down, so the second one answers");
            AbilityServerHandler.onRelease(sp, OVERDRIVE, Optional.empty());
            helper.assertTrue(released.equals(arms), "Then the second: " + released);
            helper.succeed();
        });
    }

    private static long cooldown(ServerPlayer sp, UUID arm) {
        return body(sp).abilities(arm).getFirst().cooldownRemainingTicks();
    }

    /** A hotkey travels on the item, so a modified client could take the next owner's left click. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m9b_packetsCannotAssignLeftOrRightClick(GameTestHelper helper) {
        for (String key : List.of("mouse1", "mouse2", "ctrl+mouse1")) {
            ServerPlayer sp = patient(helper, "M9bClick");
            operate(helper, sp, ProcedureStep.replace(implant("cyber_arm"), BodyParts.LEFT_ARM));
            UUID arm = body(sp).implants().getFirst().instanceId();
            AbilityServerHandler.onAssignHotkey(sp, arm, OVERDRIVE, Optional.of(key));
            helper.assertTrue(body(sp).hotkeys(arm).isEmpty(), key + " must be rejected");
        }
        ServerPlayer sp = patient(helper, "M9bSideButton");
        operate(helper, sp, ProcedureStep.replace(implant("cyber_arm"), BodyParts.LEFT_ARM));
        UUID arm = body(sp).implants().getFirst().instanceId();
        AbilityServerHandler.onAssignHotkey(sp, arm, OVERDRIVE, Optional.of("mouse4"));
        helper.assertTrue(body(sp).hotkeys(arm).equals(Map.of(OVERDRIVE, Hotkey.mouse(3))), "Side buttons still work");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m9b_hotkeyPacketsAreBounded(GameTestHelper helper) {
        AbilityPayloads.AssignHotkey packet = new AbilityPayloads.AssignHotkey(UUID.randomUUID(), OVERDRIVE,
                Optional.of("ctrl+alt+shift+right_bracket"));
        ByteBuf buf = Unpooled.buffer();
        AbilityPayloads.AssignHotkey.STREAM_CODEC.encode(buf, packet);
        helper.assertTrue(AbilityPayloads.AssignHotkey.STREAM_CODEC.decode(buf).equals(packet), "Round trip");
        boolean rejected = false;
        try {
            AbilityPayloads.AssignHotkey.STREAM_CODEC.encode(Unpooled.buffer(),
                    new AbilityPayloads.AssignHotkey(UUID.randomUUID(), OVERDRIVE, Optional.of("x".repeat(1000))));
        } catch (EncoderException | DecoderException expected) {
            rejected = true;
        }
        helper.assertTrue(rejected, "An oversized key name does not fit the packet");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m9b_theOwnerSyncSaysWhichResourcesMatter(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M9bHud");
        helper.assertTrue(synced(sp).rule(ENERGY) == ResourceHud.Rule.WHEN_NOT_FULL, "Nobody uses the pool");
        helper.assertTrue(synced(sp).rule(ex("capacity")) == ResourceHud.Rule.NEVER, "Allocations only on request");
        operate(helper, sp, ProcedureStep.addExtension(implant("battery"),
                new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a")));
        helper.assertTrue(synced(sp).rule(ENERGY) == ResourceHud.Rule.ALWAYS, "The battery uses it");
        helper.succeed();
    }

    /** What the client reads from the owner sync. */
    private static OwnerResources synced(ServerPlayer sp) {
        ByteBuf buf = Unpooled.buffer();
        OwnerResources.STREAM_CODEC.encode(buf,
                AnatomicaNetwork.ownerBodyPayload(sp, sp.getData(BodyAttachments.BODY)).resources());
        return OwnerResources.STREAM_CODEC.decode(buf);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m9b_zoomsAndHudBlocksReachTheClient(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M9bZoomer");
        operate(helper, sp, ProcedureStep.replace(implant("binocular_eyes"), BodyParts.LEFT_EYE),
                ProcedureStep.addExtension(implant("night_lens"), new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a")));
        UUID eye = only(sp, "binocular_eyes");
        helper.assertTrue(AnatomicaApi.runtime().setHotkey(sp, eye, ZOOM, Optional.of(Hotkey.mouse(3))) == BindResult.OK,
                "A zoom takes a hotkey");
        helper.assertTrue(AnatomicaApi.runtime().activateAbility(sp, eye, ZOOM) == ActivationResult.UNKNOWN_ABILITY,
                "The server never runs a zoom");

        ByteBuf buf = Unpooled.buffer();
        BodyStreamCodecs.DATAPACK_STREAM_CODEC.encode(buf, AnatomicaRuntime.body().serverDataPack());
        AnatomicaDataPack client = BodyStreamCodecs.DATAPACK_STREAM_CODEC.decode(buf);
        BodyState state = sp.getData(BodyAttachments.BODY);
        var evaluated = AnatomicaRuntime.body().evaluate(sp);
        helper.assertTrue(ViewPlan.of(client, state, evaluated).zoom(eye, IdConvert.toCore(ZOOM)).orElseThrow()
                .levels().size() == 3, "The client knows the zoom");
        helper.assertTrue(HudRows.abilities(client, state, evaluated).equals(List.of(
                new HudRows.AbilityRow(eye, IdConvert.toCore(ZOOM)),
                new HudRows.AbilityRow(only(sp, "night_lens"), IdConvert.toCore(ex("lens"))))),
                "One row for the hotkey and one from the hud block");
        AnatomicaApi.runtime().disable(sp, eye, 20);
        helper.assertTrue(ViewPlan.of(client, sp.getData(BodyAttachments.BODY), AnatomicaRuntime.body().evaluate(sp))
                .zoom(eye, IdConvert.toCore(ZOOM)).isEmpty(), "A disabled eye cannot zoom");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m9b_notificationsSurviveTheWire(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M9bNotified");
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), sp.registryAccess(), ConnectionType.NEOFORGE);
        for (ItemStack icon : List.of(ItemStack.EMPTY, new ItemStack(Items.REDSTONE))) {
            NotificationPayload.STREAM_CODEC.encode(buf, new NotificationPayload(
                    new Notification(icon, Component.literal("Low power"), 0xFF8800)));
            Notification read = NotificationPayload.STREAM_CODEC.decode(buf).notification();
            helper.assertTrue(ItemStack.matches(read.icon(), icon) && read.color() == 0xFF8800
                    && read.text().getString().equals("Low power"), "Round trip: " + read);
        }
        AnatomicaApi.notifications().send(sp, new Notification(ItemStack.EMPTY, Component.literal("x"), 0));
        helper.succeed();
    }
}
