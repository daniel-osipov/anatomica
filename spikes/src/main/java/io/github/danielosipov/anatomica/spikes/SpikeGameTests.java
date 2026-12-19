package io.github.danielosipov.anatomica.spikes;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Automated NeoForge GameTests verifying Spikes 1, 4, and 5 in-engine.
 */
@GameTestHolder(AnatomicaSpikesMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpikeGameTests {
    private static final ResourceLocation TEST_SCALE_ID =
            ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, "test_scale");

    private SpikeGameTests() {}

    public static void register(RegisterGameTestsEvent event) {
        event.register(SpikeGameTests.class);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void spike1_leglessHitboxAndScale(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        // empty.nbt has stone floor at relative y=1 (structure origin) and air at y=2..5
        player.moveTo(helper.absoluteVec(new Vec3(2.5, 2.0, 2.5)));
        SpikeState.setAndSync(player, SpikeState.DEFAULT.withLegs(true, true));

        // EntityEvent.Size updates active bbHeight / eyeHeight via refreshDimensions()
        helper.assertTrue(Math.abs(player.getBbHeight() - 1.125F) < 0.02F,
                "Expected legless standing height ~1.125, got " + player.getBbHeight());
        helper.assertTrue(Math.abs(player.getEyeHeight() - 0.95F) < 0.02F,
                "Expected legless standing eyeHeight ~0.95, got " + player.getEyeHeight());

        // Crouching pose drops below 1.0 block (fits 1-block gap)
        player.setPose(Pose.CROUCHING);
        player.refreshDimensions();
        helper.assertTrue(player.getBbHeight() < 1.0F,
                "Expected legless crouching height < 1.0 for 1-block gaps, got " + player.getBbHeight());

        // Forced-pose clearance under a 1-block ceiling (stone block at y=3 above floor y=1 -> 1-block air gap at y=2)
        helper.setBlock(new net.minecraft.core.BlockPos(2, 3, 2), net.minecraft.world.level.block.Blocks.STONE);
        player.setPose(Pose.STANDING);
        Spike1Legless.updateLeglessPose(player, SpikeState.get(player));
        helper.assertTrue(player.getForcedPose() == Pose.CROUCHING,
                "Expected setForcedPose(CROUCHING) inside 1-block gap, got " + player.getForcedPose());
        player.refreshDimensions();
        helper.assertTrue(player.getBbHeight() < 1.0F,
                "Expected actual hitbox height < 1.0 inside 1-block gap, got " + player.getBbHeight());

        // Clear ceiling, restore standing, then multiply by Attributes.SCALE = 1.425 (Space Marine height)
        helper.setBlock(new net.minecraft.core.BlockPos(2, 3, 2), net.minecraft.world.level.block.Blocks.AIR);
        Spike1Legless.updateLeglessPose(player, SpikeState.get(player));
        var scaleAttr = player.getAttribute(Attributes.SCALE);
        helper.assertTrue(scaleAttr != null, "SCALE attribute missing");
        scaleAttr.addTransientModifier(new AttributeModifier(
                TEST_SCALE_ID, 0.425, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        player.setPose(Pose.STANDING);
        player.refreshDimensions();
        helper.assertTrue(Math.abs(player.getBbHeight() - (1.125F * 1.425F)) < 0.03F,
                "Expected scaled legless height ~1.603, got " + player.getBbHeight());

        // Transient movement/jump modifiers applied, then cleared on reset
        helper.assertTrue(player.getAttribute(Attributes.MOVEMENT_SPEED).getModifiers().stream()
                .anyMatch(m -> m.id().getNamespace().equals(AnatomicaSpikesMod.MOD_ID)),
                "Expected legless speed modifier");
        SpikeState.setAndSync(player, SpikeState.DEFAULT);
        Spike1Legless.updateLeglessPose(player, SpikeState.get(player));
        helper.assertTrue(player.getForcedPose() == null, "Expected forcedPose cleared on reset");
        helper.assertTrue(player.getAttribute(Attributes.MOVEMENT_SPEED).getModifiers().stream()
                .noneMatch(m -> m.id().getNamespace().equals(AnatomicaSpikesMod.MOD_ID)),
                "Expected legless speed modifier removed on reset");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void spike4_mainHandAndArmlessHeadbuttAndMouthSlot(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);

        // One arm missing (right): main arm swaps server-side to LEFT, then restores to RIGHT.
        SpikeState.setAndSync(player, SpikeState.DEFAULT.withArms(false, true));
        helper.assertTrue(player.getMainArm() == HumanoidArm.LEFT,
                "Expected main arm swapped to LEFT when right arm missing");
        SpikeState.setAndSync(player, SpikeState.DEFAULT);
        helper.assertTrue(player.getMainArm() == HumanoidArm.RIGHT,
                "Expected main arm restored to RIGHT");

        // Both arms missing: holding a diamond sword still deals flat 1.0 headbutt damage.
        SpikeState.setAndSync(player, SpikeState.DEFAULT.withArms(true, true));
        player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        player.getInventory().selected = 0;

        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, 2, 1, 2);
        float beforeHp = pig.getHealth();
        player.attack(pig);
        float dealt = beforeHp - pig.getHealth();
        helper.assertTrue(Math.abs(dealt - 1.0F) < 0.01F,
                "Expected armless headbutt damage 1.0 ignoring diamond sword, dealt=" + dealt);

        // Mouth slot (Hotbar Slot 0) holds sword: incompatible item pickup MUST be blocked.
        Vec3 pos = helper.absoluteVec(new Vec3(2.5, 1.5, 2.5));
        ItemEntity appleDrop = new ItemEntity(helper.getLevel(), pos.x, pos.y, pos.z, new ItemStack(Items.APPLE));
        var blockedPickup = new ItemEntityPickupEvent.Pre(player, appleDrop);
        NeoForge.EVENT_BUS.post(blockedPickup);
        helper.assertTrue(blockedPickup.canPickup().isFalse(),
                "Expected pickup blocked when mouth slot 0 holds incompatible item");

        // Empty mouth slot 0: pickup is permitted (DEFAULT / not FALSE).
        player.getInventory().setItem(0, ItemStack.EMPTY);
        var allowedPickup = new ItemEntityPickupEvent.Pre(player, appleDrop);
        NeoForge.EVENT_BUS.post(allowedPickup);
        helper.assertTrue(!allowedPickup.canPickup().isFalse(),
                "Expected pickup allowed when mouth slot 0 is empty");

        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void spike4_noDigestionPreservesGoldenAppleEffects(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.getFoodData().setFoodLevel(6);
        player.getFoodData().setSaturation(0.0F);
        SpikeState.setAndSync(player, SpikeState.DEFAULT.withDigestionMissing(true));

        ItemStack gapple = new ItemStack(Items.GOLDEN_APPLE);
        var startEvent = new LivingEntityUseItemEvent.Start(
                player, gapple, net.minecraft.world.InteractionHand.MAIN_HAND, gapple.getUseDuration(player));
        NeoForge.EVENT_BUS.post(startEvent);
        helper.assertTrue(!startEvent.isCanceled(), "Golden Apple eating should not be canceled");

        ItemStack after = gapple.finishUsingItem(helper.getLevel(), player);
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(player, gapple, 0, after));

        helper.assertTrue(player.getFoodData().getFoodLevel() == 6,
                "Expected 0 hunger gain with no_digestion, got " + player.getFoodData().getFoodLevel());
        helper.assertTrue(player.getFoodData().getSaturationLevel() == 0.0F,
                "Expected 0 saturation gain with no_digestion, got " + player.getFoodData().getSaturationLevel());
        helper.assertTrue(player.hasEffect(net.minecraft.world.effect.MobEffects.ABSORPTION),
                "Expected Golden Apple Absorption effect preserved with no_digestion");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void spike5_corpseInvulnerabilityVoidAndLazyDespawn(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "SpikeCorpseTester");
        sp.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        SpikeState.setAndSync(sp, SpikeState.DEFAULT.withArms(true, false));

        // 1. Non-void death spawns corpse with missing mask, invulnerable to fire/explosion/attack
        NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(
                sp, sp.damageSources().generic()));
        var corpses = helper.getLevel().getEntities(Spike5Corpse.CORPSE_TYPE.get(), e -> e.distanceToSqr(sp) < 1.0);
        helper.assertTrue(corpses.size() == 1, "Expected 1 corpse spawned on generic death, got " + corpses.size());
        CorpseSpikeEntity corpse = corpses.getFirst();
        helper.assertTrue((corpse.getMissingMask() & 1) != 0, "Expected left-arm missing bit in corpse mask");

        corpse.hurt(sp.damageSources().onFire(), 100.0F);
        corpse.hurt(sp.damageSources().explosion(null), 100.0F);
        corpse.hurt(sp.damageSources().playerAttack(sp), 100.0F);
        helper.assertTrue(!corpse.isRemoved(), "Corpse must be invulnerable to fire/explosion/attack");

        // 2. Cooldown pauses max_lifetime; uncooled expires lazily
        corpse.setMaxLifetimeTicks(100L);
        corpse.setCooled(true);
        corpse.evaluateLifecycle(corpse.getCreatedWorldTime() + 500L);
        helper.assertTrue(!corpse.isRemoved(), "Cooled corpse must not expire");

        corpse.setCooled(false);
        corpse.evaluateLifecycle(corpse.getCreatedWorldTime() + 100L);
        helper.assertTrue(corpse.isRemoved(), "Uncooled corpse must despawn once max_lifetime elapses");

        // 3. Void death does NOT spawn corpse
        NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(
                sp, sp.damageSources().fellOutOfWorld()));
        var afterVoid = helper.getLevel().getEntities(Spike5Corpse.CORPSE_TYPE.get(), e -> !e.isRemoved() && e.distanceToSqr(sp) < 1.0);
        helper.assertTrue(afterVoid.isEmpty(), "Void death must not spawn corpse");

        // 4. Empty contents auto-despawn
        CorpseSpikeEntity emptyCorpse = Spike5Corpse.spawnFor(sp, 72000L);
        emptyCorpse.setRemainingContents(0);
        emptyCorpse.evaluateLifecycle(emptyCorpse.getCreatedWorldTime() + 1L);
        helper.assertTrue(emptyCorpse.isRemoved(), "Corpse with 0 remaining contents must despawn");

        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void spike8_conditionRegistryAndPatchedImplants(GameTestHelper helper) {
        var reg = Spike8Registries.CONDITION_TYPES;
        helper.assertTrue(reg.containsKey(ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, "always")),
                "Own condition type must be registered");
        var flag = reg.get(ResourceLocation.fromNamespaceAndPath("spike_other", "flag"));
        helper.assertTrue(flag != null, "Foreign-namespace condition type must be registered");
        var params = new com.google.gson.JsonObject();
        params.addProperty("flag", true);
        helper.assertTrue(flag.test(params), "Foreign condition type must evaluate");

        var arm = Spike8Registries.implants().get(ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, "cyber_arm"));
        helper.assertTrue(arm != null, "cyber_arm must load");
        var slots = arm.getAsJsonObject("provided_slots");
        helper.assertTrue(!slots.has("forearm") && slots.has("wrist"),
                "Patches must merge in ID order (a adds wrist, b removes forearm): " + slots);
        helper.assertTrue(arm.getAsJsonArray("tags").size() == 1, "$add then $remove must cancel out: " + arm.get("tags"));
        helper.assertTrue(arm.get("custom_model_data").getAsInt() == 4202, "Later patch must win scalar");
        helper.assertTrue(!arm.has("target"), "target field must be stripped from merged definition");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void spike8_implantStackUnknownIdAndCustomModelData(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        var known = Spike8Registries.createStack(ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, "cyber_arm"));
        var cmd = known.get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
        helper.assertTrue(cmd != null && cmd.value() == 4202, "custom_model_data must come from patched definition");

        var unknownId = ResourceLocation.fromNamespaceAndPath("removed_mod", "ghost_eye");
        var unknown = Spike8Registries.createStack(unknownId);
        var tag = unknown.save(registries);
        var reloaded = ItemStack.parse(registries, tag).orElseThrow();
        helper.assertTrue(unknownId.equals(reloaded.get(Spike8Registries.IMPLANT_ID.get())),
                "Unknown implant ID must survive save/load");
        helper.assertTrue(Spike8Registries.describe(reloaded).getString().startsWith("Unknown implant"),
                "Tooltip must fall back for unknown implants");

        // Network round-trip of the component on a registry-aware buffer
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), registries);
        ItemStack.STREAM_CODEC.encode(buf, unknown);
        var decoded = ItemStack.STREAM_CODEC.decode(buf);
        helper.assertTrue(unknownId.equals(decoded.get(Spike8Registries.IMPLANT_ID.get())),
                "Unknown implant ID must survive network sync");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void spike8_reloadReplacesImplantsLive(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Spike8Registries.overrideImplantsForTest(java.util.Map.of());
        int syncBefore = Spike8Registries.SYNC_EVENTS.get();
        var future = server.reloadResources(server.getPackRepository().getSelectedIds());
        helper.succeedWhen(() -> {
            helper.assertTrue(future.isDone(), "reload pending");
            helper.assertTrue(!future.isCompletedExceptionally(), "reload failed");
            helper.assertTrue(Spike8Registries.implants().size() == 1,
                    "Reload must repopulate implants, got " + Spike8Registries.implants().keySet());
            helper.assertTrue(Spike8Registries.SYNC_EVENTS.get() > syncBefore, "OnDatapackSyncEvent must fire on reload");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void spike12_freshnessCodecLazyMathAndCooling(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        ItemStack arm = Spike12Decay.attach(new ItemStack(Items.BEEF, 3), 100L, 1000L, false);
        var reloaded = ItemStack.parse(registries, arm.save(registries)).orElseThrow();
        helper.assertTrue(arm.get(Spike12Decay.FRESHNESS.get()).equals(reloaded.get(Spike12Decay.FRESHNESS.get())),
                "Freshness survives save/load");
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), registries);
        ItemStack.STREAM_CODEC.encode(buf, arm);
        helper.assertTrue(arm.get(Spike12Decay.FRESHNESS.get()).equals(
                ItemStack.STREAM_CODEC.decode(buf).get(Spike12Decay.FRESHNESS.get())), "Freshness survives network sync");

        helper.assertTrue(Spike12Decay.resolve(arm, 1050L) == arm, "Not yet spoiled at 50/100");
        ItemStack rotten = Spike12Decay.resolve(arm, 1100L);
        helper.assertTrue(rotten.is(Items.ROTTEN_FLESH) && rotten.getCount() == 3, "Converts at 100 keeping the count");
        ItemStack vial = Spike12Decay.attach(new ItemStack(Items.POTION), 10L, 0L, true);
        helper.assertTrue(Spike12Decay.resolve(vial, 500L) == vial && Spike12Decay.isSpoiled(vial, 500L),
                "stay_spoiled keeps the item but marks it spoiled");

        long[] clock = {2000L};
        var cryo = new Spike12Decay.CryoContainer(1, () -> clock[0]);
        ItemStack organ = Spike12Decay.attach(new ItemStack(Items.BEEF), 100L, 2000L, false);
        cryo.setItem(0, organ);
        clock[0] = 9000L;
        ItemStack out = cryo.removeItem(0, 1);
        helper.assertTrue(out.get(Spike12Decay.FRESHNESS.get()).remainingAt(9000L) == 100L, "Cryo paused decay");
        helper.assertTrue(out.get(Spike12Decay.FRESHNESS.get()).remainingAt(9040L) == 60L, "Decay resumes after extraction");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void spike12_lazyConversionOnContainerOpenAndInventorySweep(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "Spike12Opener");
        long now = helper.getLevel().getGameTime();
        var chest = new net.minecraft.world.SimpleContainer(27);
        chest.setItem(0, Spike12Decay.attach(new ItemStack(Items.BEEF, 2), 10L, now - 500L, false));
        chest.setItem(1, Spike12Decay.attach(new ItemStack(Items.BEEF, 1), 10_000L, now, false));
        var menu = net.minecraft.world.inventory.ChestMenu.threeRows(1, sp.getInventory(), chest);
        NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Open(sp, menu));
        helper.assertTrue(chest.getItem(0).is(Items.ROTTEN_FLESH) && chest.getItem(0).getCount() == 2,
                "Spoiled stack converted in place: " + chest.getItem(0));
        helper.assertTrue(chest.getItem(1).is(Items.BEEF), "Fresh stack untouched");
        int total = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            total += chest.getItem(i).getCount();
        }
        helper.assertTrue(total == 3, "No duplication, total=" + total);

        sp.getInventory().setItem(5, Spike12Decay.attach(new ItemStack(Items.BEEF), 10L, now - 500L, false));
        NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(sp));
        helper.assertTrue(sp.getInventory().getItem(5).is(Items.ROTTEN_FLESH), "Inventory sweep converted the stack");
        helper.succeed();
    }

    private static ServerPlayer survivalPatient(GameTestHelper helper, String name, boolean holdsTotem) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, name);
        sp.setGameMode(GameType.SURVIVAL);
        if (holdsTotem) {
            sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        }
        return sp;
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void spike6_totemModesThroughVanillaTotemPath(GameTestHelper helper) {
        for (Spike6Procedures.TotemMode mode : Spike6Procedures.TotemMode.values()) {
            ServerPlayer sp = survivalPatient(helper, "Spike6" + mode.ordinal(), true);
            Spike6Procedures.Running running = Spike6Procedures.start(sp, java.util.Optional.empty());
            running.totemMode = mode;
            Spike6Procedures.Outcome outcome = Spike6Procedures.lethalComplication(sp, running);
            String ctx = mode + " -> " + outcome + ", state=" + running.state + ", reason=" + running.abortReason
                    + ", health=" + sp.getHealth() + ", hand=" + sp.getMainHandItem();
            switch (mode) {
                case GUARANTEED_SUCCESS -> helper.assertTrue(outcome == Spike6Procedures.Outcome.TOTEM_SUCCESS
                        && sp.isAlive() && sp.getMainHandItem().isEmpty()
                        && running.state == Spike6Procedures.State.COMPLETED, ctx);
                case SURVIVE_ONLY -> helper.assertTrue(outcome == Spike6Procedures.Outcome.TOTEM_SURVIVED
                        && sp.isAlive() && sp.getMainHandItem().isEmpty()
                        && "totem_survived".equals(running.abortReason), ctx);
                case CUSTOM_HANDLING -> helper.assertTrue(outcome == Spike6Procedures.Outcome.TOTEM_CUSTOM
                        && sp.isAlive() && sp.getMainHandItem().isEmpty()
                        && running.state == Spike6Procedures.State.RUNNING && Spike6Procedures.isLocked(sp.getUUID()), ctx);
                case NO_EFFECT -> helper.assertTrue(outcome == Spike6Procedures.Outcome.DIED && sp.isDeadOrDying()
                        && "patient_died".equals(running.abortReason) && running.abortCount == 1, ctx);
            }
            if (running.state == Spike6Procedures.State.RUNNING) {
                Spike6Procedures.complete(running);
            }
            helper.assertTrue(!Spike6Procedures.isLocked(sp.getUUID()) && running.unlockCount == 1,
                    mode + ": unlocked exactly once, count=" + running.unlockCount);
            AnatomicaSpikesMod.LOGGER.info("Spike6 {}", ctx);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void spike6_deathWithoutTotemAndLogoutAbortOnce(GameTestHelper helper) {
        ServerPlayer patient = survivalPatient(helper, "Spike6NoTotem", false);
        Spike6Procedures.Running running = Spike6Procedures.start(patient, java.util.Optional.empty());
        Spike6Procedures.Outcome outcome = Spike6Procedures.lethalComplication(patient, running);
        helper.assertTrue(outcome == Spike6Procedures.Outcome.DIED && patient.isDeadOrDying(), "Died without a Totem");
        helper.assertTrue("patient_died".equals(running.abortReason) && running.abortCount == 1 && running.unlockCount == 1,
                "Death aborted once: " + running.abortReason + " x" + running.abortCount);
        Spike6Procedures.abort(running, "late_duplicate");
        helper.assertTrue(running.abortCount == 1, "A second abort is a no-op");

        ServerPlayer p2 = survivalPatient(helper, "Spike6Patient", false);
        ServerPlayer surgeon = survivalPatient(helper, "Spike6Surgeon", false);
        Spike6Procedures.Running bySurgeon = Spike6Procedures.start(p2, java.util.Optional.of(surgeon));
        boolean secondStartRejected = false;
        try {
            Spike6Procedures.start(p2, java.util.Optional.empty());
        } catch (IllegalStateException expected) {
            secondStartRejected = true;
        }
        helper.assertTrue(secondStartRejected, "Body lock rejects a concurrent start");
        NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(surgeon));
        helper.assertTrue("surgeon_logged_out".equals(bySurgeon.abortReason) && !Spike6Procedures.isLocked(p2.getUUID()),
                "Surgeon logout aborts: " + bySurgeon.abortReason);

        Spike6Procedures.Running byPatient = Spike6Procedures.start(p2, java.util.Optional.empty());
        NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(p2));
        helper.assertTrue("patient_logged_out".equals(byPatient.abortReason), "Patient logout aborts");

        Spike6Procedures.Running stopping = Spike6Procedures.start(p2, java.util.Optional.empty());
        Spike6Procedures.abortAll();
        helper.assertTrue("server_stopping".equals(stopping.abortReason) && stopping.unlockCount == 1, "Server stop aborts");

        ServerPlayer creative = survivalPatient(helper, "Spike6Creative", false);
        creative.setGameMode(GameType.CREATIVE);
        Spike6Procedures.Running spared = Spike6Procedures.start(creative, java.util.Optional.empty());
        helper.assertTrue(Spike6Procedures.lethalComplication(creative, spared) == Spike6Procedures.Outcome.SPARED
                && creative.isAlive() && spared.state == Spike6Procedures.State.RUNNING,
                "Creative patients are invulnerable: the complication is SPARED, procedure keeps running");
        Spike6Procedures.abort(spared, "cleanup");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void spike7_playTimeWorldTimeAndBackwardClock(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "Spike7Clock");
        long before = Spike7Clocks.playTime(sp);
        for (int i = 0; i < 5; i++) {
            sp.doTick(); // connection.tick() -> doTick() -> Player.tick() awards Stats.PLAY_TIME
        }
        long after = Spike7Clocks.playTime(sp);
        helper.assertTrue(after - before == 5, "Expected play_time +5 after 5 doTick() calls, got " + (after - before));

        var server = helper.getLevel().getServer();
        var nether = server.getLevel(net.minecraft.world.level.Level.NETHER);
        helper.assertTrue(nether == null || nether.getGameTime() == server.overworld().getGameTime(),
                "Expected identical game time across dimensions");
        helper.assertTrue(helper.getLevel().getGameTime() == Spike7Clocks.worldTime(server),
                "Expected test level game time == overworld game time");

        helper.assertTrue(Spike7Clocks.elapsed(1000L, 400L) == 0L, "Backward clock must not go negative");
        helper.assertTrue(Spike7Clocks.elapsed(400L, 1000L) == 600L, "Forward elapsed mismatch");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void spike7_ownedMobEffectRefreshAndRemoval(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "Spike7Effect");
        var nv = net.minecraft.world.effect.MobEffects.NIGHT_VISION;
        int duration = 300;
        int refreshBelow = 220;

        // Owned effect only: refresh keeps it above the 200-tick night-vision flicker threshold; removal works.
        helper.assertTrue(Spike7Clocks.refreshOwned(sp, nv, 0, duration, refreshBelow), "Expected initial apply");
        helper.assertTrue(!Spike7Clocks.refreshOwned(sp, nv, 0, duration, refreshBelow), "Expected no refresh above threshold");
        helper.assertTrue(!sp.getEffect(nv).endsWithin(200), "Expected no flicker window");
        helper.assertTrue(Spike7Clocks.removeOwned(sp, nv, 0, duration), "Expected owned removal");
        helper.assertTrue(sp.getEffect(nv) == null, "Expected effect gone");

        // A longer potion of the same amplifier wins; ours never strips it.
        sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(nv, 3600, 0));
        Spike7Clocks.refreshOwned(sp, nv, 0, duration, refreshBelow);
        helper.assertTrue(!Spike7Clocks.removeOwned(sp, nv, 0, duration), "Must not remove a foreign longer effect");
        helper.assertTrue(sp.getEffect(nv) != null && sp.getEffect(nv).getDuration() > duration, "Potion must survive");
        sp.removeEffect(nv);

        // Our stronger instance on top of a weaker potion: removal restores the hidden potion.
        sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(nv, 3600, 0));
        helper.assertTrue(Spike7Clocks.refreshOwned(sp, nv, 1, duration, refreshBelow), "Expected stronger owned apply");
        helper.assertTrue(sp.getEffect(nv).getAmplifier() == 1, "Expected ours on top");
        helper.assertTrue(Spike7Clocks.removeOwned(sp, nv, 1, duration), "Expected owned removal over hidden potion");
        var restored = sp.getEffect(nv);
        helper.assertTrue(restored != null && restored.getAmplifier() == 0 && restored.getDuration() > duration,
                "Expected hidden potion restored, got " + restored);

        // Attribute modifiers: transient removal is immediate in the same tick.
        var speed = sp.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        var id = ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, "spike7_speed");
        speed.addTransientModifier(new AttributeModifier(id, 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        double boosted = speed.getValue();
        speed.removeModifier(id);
        helper.assertTrue(speed.getValue() < boosted && speed.getModifier(id) == null, "Expected same-tick removal");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void spike9_activationValidationAndRateLimit(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "Spike9Activate");
        sp.setGameMode(GameType.SURVIVAL);
        Spike9Abilities.reset(sp);
        helper.assertTrue(Spike9Abilities.bind(sp, 7, "glow") == Spike9Abilities.Result.BAD_SLOT, "slot range");
        helper.assertTrue(Spike9Abilities.bind(sp, 0, "nope") == Spike9Abilities.Result.UNKNOWN, "unknown ability");
        helper.assertTrue(Spike9Abilities.activate(sp, -1) == Spike9Abilities.Result.BAD_SLOT, "negative slot");
        helper.assertTrue(Spike9Abilities.activate(sp, 1) == Spike9Abilities.Result.UNBOUND, "unbound slot");
        helper.assertTrue(Spike9Abilities.bind(sp, 0, "glow") == Spike9Abilities.Result.OK, "bind");
        // The UNBOUND call above consumed the rate-limit window; wait it out.
        helper.runAfterDelay(Spike9Abilities.MIN_INTERVAL_TICKS + 1, () -> {
            helper.assertTrue(Spike9Abilities.activate(sp, 0) == Spike9Abilities.Result.OK, "first activation");
            helper.assertTrue(sp.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING), "ability ran");
            helper.assertTrue(Spike9Abilities.activate(sp, 0) == Spike9Abilities.Result.RATE_LIMITED, "spam");
            helper.runAfterDelay(Spike9Abilities.MIN_INTERVAL_TICKS + 1, () -> {
                helper.assertTrue(Spike9Abilities.activate(sp, 0) == Spike9Abilities.Result.ON_COOLDOWN, "cooldown");
                sp.setGameMode(GameType.SPECTATOR);
                helper.assertTrue(Spike9Abilities.activate(sp, 0) == Spike9Abilities.Result.NOT_ALLOWED, "spectator");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void spike9_vanillaTriggersAndServerDoubleSneak(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "Spike9Trigger");
        sp.setGameMode(GameType.SURVIVAL);
        Spike9Abilities.reset(sp);
        sp.setOnGround(true);
        helper.assertTrue(!Spike9Abilities.trigger(sp, Spike9Abilities.Trigger.MID_AIR_JUMP), "grounded jump rejected");
        sp.setOnGround(false);
        helper.assertTrue(Spike9Abilities.trigger(sp, Spike9Abilities.Trigger.MID_AIR_JUMP), "mid-air jump accepted");
        helper.assertTrue(!Spike9Abilities.trigger(sp, Spike9Abilities.Trigger.DOUBLE_SNEAK), "client double sneak rejected");
        helper.assertTrue(Spike9Abilities.trigger(sp, Spike9Abilities.Trigger.ATTACK), "attack accepted");

        long t = 1000L;
        sp.setShiftKeyDown(true);
        helper.assertTrue(!Spike9Abilities.detectDoubleSneak(sp, t), "first press");
        sp.setShiftKeyDown(false);
        Spike9Abilities.detectDoubleSneak(sp, t + 2);
        sp.setShiftKeyDown(true);
        helper.assertTrue(Spike9Abilities.detectDoubleSneak(sp, t + 4), "second press within window");
        sp.setShiftKeyDown(false);
        Spike9Abilities.detectDoubleSneak(sp, t + 50);
        sp.setShiftKeyDown(true);
        helper.assertTrue(!Spike9Abilities.detectDoubleSneak(sp, t + 60), "press after window resets");
        sp.setShiftKeyDown(false);
        Spike9Abilities.detectDoubleSneak(sp, t + 100);
        sp.setShiftKeyDown(true);
        helper.assertTrue(!Spike9Abilities.detectDoubleSneak(sp, t + 100 + Spike9Abilities.DOUBLE_SNEAK_WINDOW_TICKS + 1),
                "outside window");
        helper.succeed();
    }

    private static ServerPlayer survivalVictim(GameTestHelper helper, String name) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, name);
        sp.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        sp.setGameMode(GameType.SURVIVAL);
        try {
            var field = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            field.setAccessible(true);
            field.setInt(sp, 0);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
        Spike11Death.ORDER.clear();
        return sp;
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void spike11_totemRunsBeforeDeathEventAndSavesSelfTermination(GameTestHelper helper) {
        ServerPlayer sp = survivalVictim(helper, "Spike11Totem");
        sp.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        sp.hurt(Spike11Death.source(sp, Spike11Death.SELF_TERMINATION), Float.MAX_VALUE);
        helper.assertTrue(sp.isAlive() && sp.getHealth() == 1.0F, "Totem must save from self_termination");
        helper.assertTrue(sp.getOffhandItem().isEmpty(), "Totem consumed");
        helper.assertTrue(Spike11Death.ORDER.equals(java.util.List.of("totem:OFF_HAND")),
                "Totem only, no death event: " + Spike11Death.ORDER);

        Spike11Death.ORDER.clear();
        sp.hurt(Spike11Death.source(sp, Spike11Death.SELF_TERMINATION), Float.MAX_VALUE);
        helper.assertTrue(sp.isAlive(), "Finding: a second MAX hit inside the hurt cooldown is ignored");
        sp.invulnerableTime = 0;
        Spike11Death.ORDER.clear();
        sp.hurt(Spike11Death.source(sp, Spike11Death.SELF_TERMINATION), Float.MAX_VALUE);
        helper.assertTrue(sp.isDeadOrDying(), "Without a Totem self_termination kills in Survival");
        helper.assertTrue(Spike11Death.ORDER.equals(java.util.List.of("death", "route")),
                "Death then LOWEST routing: " + Spike11Death.ORDER);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void spike11_preventDeathCancelsAndMustRestoreHealth(GameTestHelper helper) {
        ServerPlayer sp = survivalVictim(helper, "Spike11Prevent");
        Spike11Death.PREVENT.add(sp.getUUID());
        sp.hurt(sp.damageSources().generic(), Float.MAX_VALUE);
        helper.assertTrue(sp.isAlive() && sp.getHealth() == 1.0F, "Cancelled death keeps the holder alive");
        helper.assertTrue(Spike11Death.ORDER.equals(java.util.List.of("death", "prevented")),
                "Cancelled death skips LOWEST routing: " + Spike11Death.ORDER);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void spike11_totemRefusedInMissingHand(GameTestHelper helper) {
        ServerPlayer sp = survivalVictim(helper, "Spike11Armless");
        SpikeState.setAndSync(sp, SpikeState.DEFAULT.withArms(true, false));
        helper.assertTrue(sp.getMainArm() == HumanoidArm.RIGHT, "Main arm swapped to remaining right arm");
        sp.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        sp.hurt(Spike11Death.source(sp, Spike11Death.SELF_TERMINATION), Float.MAX_VALUE);
        helper.assertTrue(sp.isDeadOrDying(), "Totem in the missing (left) hand must not save");
        helper.assertTrue(Spike11Death.ORDER.contains("totem_refused"), "refused: " + Spike11Death.ORDER);
        helper.assertTrue(sp.getStats().getValue(net.minecraft.stats.Stats.ITEM_USED.get(Items.TOTEM_OF_UNDYING)) == 0,
                "Refused Totem is not used");

        ServerPlayer other = survivalVictim(helper, "Spike11OneArm");
        SpikeState.setAndSync(other, SpikeState.DEFAULT.withArms(true, false));
        other.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        other.hurt(Spike11Death.source(other, Spike11Death.SELF_TERMINATION), Float.MAX_VALUE);
        helper.assertTrue(other.isAlive(), "Totem in the remaining hand saves");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void spike11_routingVisibleInCloneAndVoidDetected(GameTestHelper helper) {
        var rules = helper.getLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY);
        boolean before = rules.get();
        try {
            rules.set(false, helper.getLevel().getServer());
            ServerPlayer sp = survivalVictim(helper, "Spike11Route");
            sp.hurt(sp.damageSources().generic(), Float.MAX_VALUE);
            helper.assertTrue(sp.getData(Spike11Death.ROUTE.get()).equals("keep=false,void=false"),
                    "route: " + sp.getData(Spike11Death.ROUTE.get()));
            ServerPlayer respawned = new ServerPlayer(sp.server, helper.getLevel(), sp.getGameProfile(),
                    ClientInformation.createDefault());
            respawned.restoreFrom(sp, false);
            net.neoforged.neoforge.event.EventHooks.onPlayerClone(respawned, sp, true);
            helper.assertTrue(respawned.getData(Spike11Death.ROUTE.get()).equals("keep=false,void=false"),
                    "Clone sees data written during LivingDeathEvent");

            rules.set(true, helper.getLevel().getServer());
            ServerPlayer voided = survivalVictim(helper, "Spike11Void");
            voided.hurt(voided.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
            helper.assertTrue(voided.getData(Spike11Death.ROUTE.get()).equals("keep=true,void=true"),
                    "void route: " + voided.getData(Spike11Death.ROUTE.get()));
        } finally {
            rules.set(before, helper.getLevel().getServer());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void spike11_graceTimerPersistsPausesAndRestartsAfterTotem(GameTestHelper helper) {
        ServerPlayer sp = survivalVictim(helper, "Spike11Grace");
        sp.setData(Spike11Death.GRACE.get(), 3);
        Spike11Death.tickGrace(sp);
        Spike11Death.tickGrace(sp);
        helper.assertTrue(sp.getData(Spike11Death.GRACE.get()) == 1, "counts down");

        net.minecraft.nbt.CompoundTag saved = sp.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        ServerPlayer reloaded = createConnectedMockServerPlayer(helper, "Spike11Grace");
        reloaded.load(saved);
        helper.assertTrue(reloaded.getData(Spike11Death.GRACE.get()) == 1, "remaining ticks survive save/load");

        sp.setGameMode(GameType.CREATIVE);
        Spike11Death.tickGrace(sp);
        helper.assertTrue(sp.getData(Spike11Death.GRACE.get()) == 1, "paused in Creative");
        sp.setGameMode(GameType.SURVIVAL);
        Spike11Death.tickGrace(sp);
        helper.assertTrue(sp.getData(Spike11Death.GRACE.get()) == 0, "resumes in Survival");

        sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        Spike11Death.tickGrace(sp);
        helper.assertTrue(sp.isAlive(), "Totem saves from vital failure");
        helper.assertTrue(sp.getData(Spike11Death.GRACE.get()) == Spike11Death.GRACE_FULL_TICKS,
                "Totem restarts grace at full length");
        sp.setData(Spike11Death.GRACE.get(), 0);
        sp.invulnerableTime = 0;
        Spike11Death.tickGrace(sp);
        helper.assertTrue(sp.isDeadOrDying(), "Vital failure kills without a Totem");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void spike11_attachmentOnPlainCorpseEntityRoundTrips(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "Spike11Corpse");
        sp.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        CorpseSpikeEntity corpse = Spike5Corpse.spawnFor(sp, 72000L);
        corpse.setData(Spike11Death.CORPSE_BODY.get(), "body-copy");
        net.minecraft.nbt.CompoundTag saved = corpse.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        CorpseSpikeEntity reloaded = Spike5Corpse.CORPSE_TYPE.get().create(helper.getLevel());
        reloaded.load(saved);
        helper.assertTrue("body-copy".equals(reloaded.getData(Spike11Death.CORPSE_BODY.get())),
                "Attachment on a plain Entity survives save/load (chunk unload)");
        corpse.discard();
        helper.succeed();
    }

    private static ServerPlayer createConnectedMockServerPlayer(GameTestHelper helper, String name) {
        var level = helper.getLevel();
        var server = level.getServer();
        var profile = new GameProfile(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes()), name);
        var sp = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        var conn = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(conn);
        sp.connection = new ServerGamePacketListenerImpl(server, conn, sp, CommonListenerCookie.createInitial(profile, false));
        return sp;
    }
}
