package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.AnatomicaGameTests.createConnectedMockServerPlayer;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.Deficits;
import io.github.danielosipov.anatomica.api.decay.FreshnessApi;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSource;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.RunningProcedure;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.deficit.DeficitProfile;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.config.AnatomicaServerConfig;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import io.github.danielosipov.anatomica.internal.deficit.DeficitAccess;
import io.github.danielosipov.anatomica.internal.deficit.DeficitEnforcement;
import io.github.danielosipov.anatomica.internal.deficit.GraceTimerTicker;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * M4 GameTests: deficit rules and enforcement, grace timers, death routing, {@code prevent_death}, corpses and
 * commands. Implants come from {@code anatomica_example}, which also enables corpses.
 */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DeficitDeathGameTests {
    private static final AnatomicaId BATTERY = AnatomicaId.of("anatomica_example", "battery");
    private static final AnatomicaId VOLATILE_CORE = AnatomicaId.of("anatomica_example", "volatile_core");
    private static final AnatomicaId GUARDIAN_CHIP = AnatomicaId.of("anatomica_example", "guardian_chip");
    private static final ProcedureItemSource BENCH = new ProcedureItemSource() {
        @Override
        public boolean has(ItemStack expected) {
            return true;
        }

        @Override
        public void take(ItemStack expected) {
        }
    };

    private DeficitDeathGameTests() {}

    private static ServerPlayer survivalVictim(GameTestHelper helper, String name) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, name);
        sp.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        sp.setGameMode(GameType.SURVIVAL);
        sp.spawnInvulnerableTime = 0;
        return sp;
    }

    private static void setPart(Player player, AnatomicaId part, CorePartState state) {
        if (player instanceof ServerPlayer) {
            AnatomicaGameTests.setPart(player, part, state);
        } else { // Mock players are no procedure patients; commit the fixture body directly.
            AnatomicaRuntime.body().commitBody(player, player.getData(BodyAttachments.BODY)
                    .withPartState(AnatomicaRuntime.body().serverDataPack().schema(), part, state));
        }
    }

    private static ImplantInstanceRecord implant(AnatomicaId id, String slot) {
        UUID instance = UUID.randomUUID();
        return new ImplantInstanceRecord(instance, id, ImplantKind.EXTENSION, slot, Optional.empty(), 0L, 0L, 0L, 0.0,
                Map.of());
    }

    private static BodyState withImplants(BodyState state, ImplantInstanceRecord... implants) {
        Map<UUID, ImplantInstanceRecord> all = new LinkedHashMap<>(state.implants());
        for (ImplantInstanceRecord r : implants) {
            all.put(r.instanceId(), r);
        }
        return state.withImplants(all);
    }

    private static List<CorpseEntity> corpsesNear(GameTestHelper helper, Player player) {
        return helper.getLevel().getEntitiesOfClass(CorpseEntity.class, new AABB(player.blockPosition()).inflate(2.0),
                c -> !c.isRemoved());
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_replacesSuppressesTheOneEyeRules(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M4Eyes");
        setPart(sp, CoreIds.LEFT_EYE, CorePartState.MISSING);
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().activeDeficits().equals(java.util.Set.of(Deficits.LEFT_EYE_MISSING)),
                "One eye: " + AnatomicaApi.body(sp).orElseThrow().activeDeficits());
        setPart(sp, CoreIds.RIGHT_EYE, CorePartState.MISSING);
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().activeDeficits().equals(java.util.Set.of(Deficits.BOTH_EYES_MISSING)),
                "both_eyes_missing replaces the one-eye rules: " + AnatomicaApi.body(sp).orElseThrow().activeDeficits());
        helper.assertTrue(DeficitAccess.profile(sp).sightLoss().size() == 2, "Whole screen dark");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_lockedSlotsEjectIntoInventoryOrDrop(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M4Slots");
        sp.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        sp.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        setPart(sp, CoreIds.LEFT_LEG, CorePartState.MISSING);
        setPart(sp, CoreIds.RIGHT_LEG, CorePartState.MISSING);
        helper.assertTrue(sp.getItemBySlot(EquipmentSlot.FEET).isEmpty(), "Boots ejected");
        helper.assertTrue(sp.getInventory().contains(new ItemStack(Items.IRON_BOOTS)), "Boots moved to the inventory");

        for (int i = 0; i < sp.getInventory().items.size(); i++) {
            sp.getInventory().items.set(i, new ItemStack(Items.STONE, 64));
        }
        sp.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        DeficitEnforcement.refresh(sp);
        helper.assertTrue(sp.getItemBySlot(EquipmentSlot.LEGS).isEmpty(), "Leggings ejected");
        boolean dropped = !helper.getLevel().getEntitiesOfClass(ItemEntity.class, sp.getBoundingBox().inflate(3.0),
                e -> e.getItem().is(Items.IRON_LEGGINGS)).isEmpty();
        helper.assertTrue(dropped, "A full inventory drops the leggings");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_mainArmSwapsAndRestores(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M4MainArm");
        sp.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        setPart(sp, CoreIds.RIGHT_ARM, CorePartState.MISSING);
        helper.assertTrue(sp.getMainArm() == HumanoidArm.LEFT, "Right hand missing: main arm is the left");
        helper.assertTrue(sp.getOffhandItem().isEmpty() && sp.getInventory().contains(new ItemStack(Items.SHIELD)),
                "The offhand is locked and its shield moved to the inventory (Spec 9.3)");
        DeficitEnforcement.setAutoMainArm(sp, false);
        helper.assertTrue(sp.getMainArm() == HumanoidArm.RIGHT, "Opt-out keeps the client's choice");
        DeficitEnforcement.setAutoMainArm(sp, true);
        helper.assertTrue(sp.getMainArm() == HumanoidArm.LEFT, "Opt-in again");
        setPart(sp, CoreIds.RIGHT_ARM, CorePartState.NATURAL);
        helper.assertTrue(sp.getMainArm() == HumanoidArm.RIGHT, "Restored with the hand");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_twoHandedItemsArmlessHeadbuttAndMouthSlot(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        setPart(player, CoreIds.LEFT_ARM, CorePartState.MISSING);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
        helper.assertTrue(NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND))
                .isCanceled(), "A bow needs two hands");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SNOWBALL));
        helper.assertTrue(!NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND))
                .isCanceled(), "Snowballs work one-handed");

        setPart(player, CoreIds.RIGHT_ARM, CorePartState.MISSING);
        helper.assertTrue(NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND))
                .isCanceled(), "Armless: no item use");
        player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        player.getInventory().selected = 0;
        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, 2, 1, 2);
        float before = pig.getHealth();
        player.attack(pig);
        helper.assertTrue(Math.abs(before - pig.getHealth() - 1.0F) < 0.01F,
                "Headbutt deals the rule's flat damage, dealt=" + (before - pig.getHealth()));

        Vec3 pos = helper.absoluteVec(new Vec3(2.5, 1.5, 2.5));
        ItemEntity apple = new ItemEntity(helper.getLevel(), pos.x, pos.y, pos.z, new ItemStack(Items.APPLE));
        helper.assertTrue(NeoForge.EVENT_BUS.post(new ItemEntityPickupEvent.Pre(player, apple)).canPickup().isFalse(),
                "Mouth slot holds a sword: no pickup");
        player.getInventory().setItem(0, ItemStack.EMPTY);
        helper.assertTrue(!NeoForge.EVENT_BUS.post(new ItemEntityPickupEvent.Pre(player, apple)).canPickup().isFalse(),
                "Empty mouth slot: pickup allowed");
        player.getInventory().selected = 3;
        player.getInventory().setItem(3, new ItemStack(Items.APPLE));
        helper.assertTrue(NeoForge.EVENT_BUS.post(new ItemEntityPickupEvent.Pre(player, apple)).canPickup().isFalse(),
                "Vanilla would stack the apple into the selected slot, not the mouth");
        player.getInventory().setItem(3, ItemStack.EMPTY);
        player.getInventory().setItem(0, new ItemStack(Items.APPLE, 63));
        ItemEntity apples = new ItemEntity(helper.getLevel(), pos.x, pos.y, pos.z, new ItemStack(Items.APPLE, 5));
        helper.assertTrue(NeoForge.EVENT_BUS.post(new ItemEntityPickupEvent.Pre(player, apples)).canPickup().isFalse(),
                "Overflow beyond the mouth slot would spill into other slots");
        player.getInventory().setItem(0, new ItemStack(Items.APPLE, 59));
        helper.assertTrue(!NeoForge.EVENT_BUS.post(new ItemEntityPickupEvent.Pre(player, apples)).canPickup().isFalse(),
                "The whole stack fits into the mouth slot");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_noDigestionKeepsFoodEffects(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.getFoodData().setFoodLevel(6);
        player.getFoodData().setSaturation(0.0F);
        setPart(player, CoreIds.DIGESTION, CorePartState.MISSING);
        ItemStack apple = new ItemStack(Items.GOLDEN_APPLE);
        var start = NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Start(player, apple, InteractionHand.MAIN_HAND,
                apple.getUseDuration(player)));
        helper.assertTrue(!start.isCanceled(), "Eating is allowed (block_eating false)");
        ItemStack after = apple.finishUsingItem(helper.getLevel(), player);
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(player, apple, 0, after));
        helper.assertTrue(player.getFoodData().getFoodLevel() == 6, "No nutrition");
        helper.assertTrue(player.hasEffect(MobEffects.ABSORPTION), "Effects still apply");

        helper.assertTrue(!player.addEffect(new MobEffectInstance(
                MobEffects.SATURATION, 100)), "Saturation is pure nutrition: not applied");
        helper.assertTrue(!player.hasEffect(MobEffects.SATURATION), "No saturation effect");

        BlockPos cake = new BlockPos(1, 1, 1);
        helper.setBlock(cake, Blocks.CAKE);
        BlockPos abs = helper.absolutePos(cake);
        var click = NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND,
                abs, new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP,
                abs, false)));
        helper.assertTrue(click.getUseBlock().isFalse(), "Cake cannot be eaten without digestion");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_creativeSuspendsEnforcementButNotTheRules(GameTestHelper helper) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, "M4Creative");
        sp.setGameMode(GameType.SURVIVAL);
        setPart(sp, CoreIds.LEFT_ARM, CorePartState.MISSING);
        var mining = sp.getAttribute(Attributes.BLOCK_BREAK_SPEED);
        helper.assertTrue(mining.getModifiers().stream().anyMatch(m -> m.id().getPath().startsWith("deficit/")),
                "One-hand mining penalty applied: " + mining.getModifiers());
        sp.setGameMode(GameType.CREATIVE);
        DeficitEnforcement.onPlayerTick(new PlayerTickEvent.Post(sp));
        helper.assertTrue(mining.getModifiers().stream().noneMatch(m -> m.id().getPath().startsWith("deficit/")),
                "Creative suspends deficit modifiers");
        helper.assertTrue(DeficitAccess.enforced(sp).equals(DeficitProfile.NONE), "Nothing enforced");
        helper.assertTrue(AnatomicaApi.body(sp).orElseThrow().activeDeficits().contains(Deficits.LEFT_HAND_MISSING),
                "The rule stays active (inspect stays truthful)");
        sp.setGameMode(GameType.SURVIVAL);
        DeficitEnforcement.onPlayerTick(new PlayerTickEvent.Post(sp));
        helper.assertTrue(mining.getModifiers().stream().anyMatch(m -> m.id().getPath().startsWith("deficit/")),
                "Penalty back in Survival");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_graceTimerKillsAndTotemRestartsIt(GameTestHelper helper) {
        ServerPlayer sp = survivalVictim(helper, "M4Grace");
        long grace = AnatomicaRuntime.body().serverDataPack().model(ModelSections.PROCEDURE).vitalGraceTicks();
        setPart(sp, CoreIds.HEART, CorePartState.MISSING);
        GraceTimerTicker.tick(sp);
        AnatomicaId rule = CoreIds.id("no_circulation");
        helper.assertTrue(sp.getData(BodyAttachments.BODY).graceTimers().get(rule) == grace, "Timer starts full");
        GraceTimerTicker.tick(sp);
        helper.assertTrue(sp.getData(BodyAttachments.BODY).graceTimers().get(rule) == grace - 1, "Counts down");

        sp.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        sp.setData(BodyAttachments.BODY, sp.getData(BodyAttachments.BODY).withGraceTimers(Map.of(rule, 0)));
        GraceTimerTicker.tick(sp);
        helper.assertTrue(sp.isAlive() && sp.getOffhandItem().isEmpty(), "The Totem saves from vital failure");
        helper.assertTrue(sp.getData(BodyAttachments.BODY).graceTimers().get(rule) == grace, "Totem restarts the timer");

        sp.invulnerableTime = 0;
        sp.setData(BodyAttachments.BODY, sp.getData(BodyAttachments.BODY).withGraceTimers(Map.of(rule, 0)));
        GraceTimerTicker.tick(sp);
        helper.assertTrue(sp.isDeadOrDying(), "Vital failure kills");
        helper.assertTrue(sp.getData(BodyAttachments.BODY).graceTimers().isEmpty(), "Routing clears the timers");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_deathRoutesImplantsIntoCorpseAndDestroysVolatile(GameTestHelper helper) {
        ServerPlayer sp = survivalVictim(helper, "M4Route");
        BodyState body = withImplants(BodyState.empty(), implant(BATTERY, "anatomica:torso#bay_a"),
                implant(VOLATILE_CORE, "anatomica:torso#bay_b"))
                .withPartState(AnatomicaRuntime.body().serverDataPack().schema(), CoreIds.LEFT_EYE, CorePartState.MISSING);
        UUID battery = body.implants().values().stream().filter(i -> i.implantId().equals(BATTERY)).findFirst()
                .orElseThrow().instanceId();
        AnatomicaRuntime.body().commitBody(sp, body);
        sp.hurt(sp.damageSources().genericKill(), Float.MAX_VALUE);
        helper.assertTrue(sp.isDeadOrDying(), "Dead");

        BodyState respawn = sp.getData(BodyAttachments.BODY);
        helper.assertTrue(respawn.implants().isEmpty(), "Without keepInventory the respawned body keeps no implants");
        helper.assertTrue(respawn.parts().isEmpty(), "and is natural again: " + respawn.parts());
        List<CorpseEntity> corpses = corpsesNear(helper, sp);
        helper.assertTrue(corpses.size() == 1, "One corpse, got " + corpses.size());
        BodyState corpseBody = corpses.getFirst().getData(BodyAttachments.BODY);
        helper.assertTrue(corpseBody.implants().keySet().equals(java.util.Set.of(battery)),
                "Battery in the corpse, volatile core destroyed: " + corpseBody.implants().keySet());
        helper.assertTrue(corpseBody.parts().get(CoreIds.LEFT_EYE).state() == CorePartState.MISSING,
                "The missing eye stays missing in the corpse");
        helper.assertTrue(AnatomicaApi.corpses().find(corpses.getFirst()).orElseThrow().owner().equals(sp.getUUID()),
                "Corpse view names its owner");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_voidDeathLeavesNoCorpse(GameTestHelper helper) {
        ServerPlayer sp = survivalVictim(helper, "M4Void");
        AnatomicaRuntime.body().commitBody(sp, withImplants(BodyState.empty(), implant(BATTERY, "anatomica:torso#bay_a")));
        sp.hurt(sp.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
        helper.assertTrue(sp.isDeadOrDying(), "Dead");
        helper.assertTrue(corpsesNear(helper, sp).isEmpty(), "No corpse in the Void");
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, sp.getBoundingBox().inflate(3.0)).isEmpty(),
                "Nothing drops");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_preventDeathSavesOnceThenCoolsDown(GameTestHelper helper) {
        ServerPlayer sp = survivalVictim(helper, "M4Ward");
        AnatomicaRuntime.body().commitBody(sp, withImplants(BodyState.empty(), implant(GUARDIAN_CHIP, "anatomica:torso#bay_a")));
        sp.hurt(sp.damageSources().generic(), Float.MAX_VALUE);
        helper.assertTrue(sp.isAlive() && sp.getHealth() == 4.0F, "Ward saves with 4 health, got " + sp.getHealth());
        helper.assertTrue(sp.hasEffect(MobEffects.REGENERATION), "Ward actions ran");
        sp.invulnerableTime = 0;
        sp.hurt(sp.damageSources().generic(), Float.MAX_VALUE);
        helper.assertTrue(sp.isDeadOrDying(), "Cooling down: no second save");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_corpseIsInvulnerableAgesAndHarvestsWithRemainingFreshness(GameTestHelper helper) {
        ServerPlayer owner = createConnectedMockServerPlayer(helper, "M4Corpse");
        owner.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        CorpseEntity corpse = CorpseEntity.create(helper.getLevel(), owner, BodyState.empty(), List.of());
        helper.getLevel().addFreshEntity(corpse);
        helper.assertTrue(!corpse.hurt(helper.getLevel().damageSources().generic(), 100.0F), "Invulnerable");

        // Age the corpse by 1000 ticks through its saved clock.
        CompoundTag tag = corpse.saveWithoutId(new CompoundTag());
        tag.getCompound("clock").putLong("aged", 1000L);
        corpse.load(tag);
        long now = helper.getLevel().getGameTime();

        List<ItemStack> removed = new ArrayList<>();
        Procedure op = Procedure.builder(corpse).source(BENCH).sink(removed::add)
                .step(ProcedureStep.remove(io.github.danielosipov.anatomica.api.body.BodyParts.HEART)).build();
        RunningProcedure run = AnatomicaApi.procedures().start(op, AnatomicaApi.procedures().validate(op).warnings());
        helper.assertTrue(run.complete().isValid(), "Harvest from the corpse");
        long organ = AnatomicaRuntime.body().serverDataPack().decayTicksFor(
                new io.github.danielosipov.anatomica.core.procedure.ItemPayload.NaturalPart(CoreIds.HEART, OriginRecord.SELF))
                .orElseThrow();
        long remaining = FreshnessApi.remaining(removed.getFirst(), now).orElseThrow();
        helper.assertTrue(remaining <= organ - 1000L && remaining > organ - 1100L,
                "Heart keeps the corpse's remaining freshness, got " + remaining);

        corpse.setDecayRate(0.0);
        helper.assertTrue(AnatomicaApi.corpses().find(corpse).orElseThrow().decayRate() == 0.0, "Cooled");

        tag = corpse.saveWithoutId(new CompoundTag());
        tag.getCompound("clock").putLong("aged", AnatomicaRuntime.body().serverDataPack().corpse().maxLifetimeTicks());
        corpse.load(tag);
        corpse.evaluateLifecycle();
        helper.assertTrue(corpse.isRemoved(), "Lifetime over");

        BodyState empty = BodyState.empty();
        Map<AnatomicaId, PartRecord> missing = new LinkedHashMap<>();
        AnatomicaRuntime.body().serverDataPack().schema().parts().keySet().forEach(id -> missing.put(id,
                new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), Map.of())));
        CorpseEntity hollow = CorpseEntity.create(helper.getLevel(), owner, new BodyState(empty.formatVersion(), missing,
                Map.of(), Map.of(), 0L, 0L, Map.of(), Map.of()), List.of());
        helper.getLevel().addFreshEntity(hollow);
        hollow.evaluateLifecycle();
        helper.assertTrue(hollow.isRemoved(), "Nothing left to harvest");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_dieCommandTotemAndServerConfig(GameTestHelper helper) throws Exception {
        ServerPlayer sp = survivalVictim(helper, "M4Die");
        var dispatcher = helper.getLevel().getServer().getCommands().getDispatcher();
        var source = sp.createCommandSourceStack().withPermission(0);
        sp.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        helper.assertTrue(dispatcher.execute("anatomica die", source) == 1, "die runs for non-operators");
        helper.assertTrue(sp.isAlive() && sp.getOffhandItem().isEmpty(), "The Totem triggers");

        AnatomicaServerConfig.ALLOW_SELF_TERMINATION.set(false);
        try {
            sp.invulnerableTime = 0;
            helper.assertTrue(dispatcher.execute("anatomica die", source) == 0, "Disabled by config");
            helper.assertTrue(sp.isAlive(), "Still alive");
        } finally {
            AnatomicaServerConfig.ALLOW_SELF_TERMINATION.set(true);
        }
        helper.assertTrue(dispatcher.execute("anatomica die", source) == 1, "Enabled again");
        helper.assertTrue(sp.isDeadOrDying(), "Dead");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m4_corpseClearRemovesCorpsesInRadius(GameTestHelper helper) throws Exception {
        ServerPlayer owner = createConnectedMockServerPlayer(helper, "M4Clear");
        owner.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        CorpseEntity a = CorpseEntity.create(helper.getLevel(), owner, BodyState.empty(), List.of());
        CorpseEntity b = CorpseEntity.create(helper.getLevel(), owner, BodyState.empty(), List.of());
        helper.getLevel().addFreshEntity(a);
        helper.getLevel().addFreshEntity(b);
        var source = helper.getLevel().getServer().createCommandSourceStack().withLevel(helper.getLevel())
                .withPosition(owner.position()).withSuppressedOutput();
        int removed = helper.getLevel().getServer().getCommands().getDispatcher()
                .execute("anatomica corpse clear radius 2", source);
        helper.assertTrue(removed == 2 && a.isRemoved() && b.isRemoved(), "Both corpses removed, got " + removed);
        helper.succeed();
    }
}
