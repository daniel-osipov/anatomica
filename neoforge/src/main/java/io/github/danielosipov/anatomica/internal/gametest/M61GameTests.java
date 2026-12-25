package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.AnatomicaGameTests.createConnectedMockServerPlayer;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureCause;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSource;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.api.runtime.ResourceView;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.content.ItemServiceImpl;
import io.github.danielosipov.anatomica.internal.content.StoredItems;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.network.AnatomicaNetwork;
import io.github.danielosipov.anatomica.internal.network.BodyStreamCodecs;
import io.github.danielosipov.anatomica.internal.deficit.GraceTimerTicker;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeClocks;
import io.github.danielosipov.anatomica.internal.storage.BodyApiImpl;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import io.github.danielosipov.anatomica.internal.storage.BodyNbtCodecs;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** M6.1: vital respawn restore, the {@code permanent} ban, drowning without lungs, item round-trip, reset. */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class M61GameTests {
    private static final AnatomicaId BATTERY = AnatomicaId.of("anatomica_example", "battery");
    private static final AnatomicaId CYBER_ARM = AnatomicaId.of("anatomica_example", "cyber_arm");
    private static final AnatomicaId ENERGY = AnatomicaId.of("anatomica_example", "energy");
    private static final ProcedureItemSource BENCH = new ProcedureItemSource() {
        @Override
        public boolean has(ItemStack expected) {
            return true;
        }

        @Override
        public void take(ItemStack expected) {
        }
    };

    private M61GameTests() {}

    private static ServerPlayer victim(GameTestHelper helper, String name) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, name);
        sp.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        sp.setGameMode(GameType.SURVIVAL);
        sp.spawnInvulnerableTime = 0;
        return sp;
    }

    private static PartRecord missing() {
        return new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(), Map.of());
    }

    /** Dies with {@code keepInventory} set for this death only; routing runs synchronously inside the hit. */
    private static void dieWith(GameTestHelper helper, ServerPlayer sp, boolean keepInventory) {
        GameRules.BooleanValue rule = helper.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean before = rule.get();
        rule.set(keepInventory, helper.getLevel().getServer());
        try {
            sp.hurt(sp.damageSources().genericKill(), Float.MAX_VALUE);
        } finally {
            rule.set(before, helper.getLevel().getServer());
        }
    }

    /** The respawned body is written at death already, so an operation on the dead one would copy parts. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m61_theDeadAreNotOperatedOn(GameTestHelper helper) {
        ServerPlayer sp = victim(helper, "M61Dead");
        dieWith(helper, sp, false);
        helper.assertTrue(sp.isDeadOrDying() && !sp.isRemoved(), "Dead, but still in the level");
        List<ItemStack> taken = new ArrayList<>();
        ValidationResult check = AnatomicaApi.procedures().applyInstant(sp, List.of(ProcedureStep.remove(BodyParts.LEFT_ARM)),
                taken::add, ProcedureCause.INJURY).validation();
        helper.assertTrue(check.errors().stream().map(ValidationMessage::code).toList().equals(List.of("patient_unavailable")),
                "Refused: " + check.messages());
        // Whoever leaves the game dead comes back without the flag, but with the time since death.
        sp.removeData(BodyAttachments.DEATH_ROUTED);
        sp.deathTime = 1;
        helper.assertTrue(!AnatomicaApi.procedures().applyInstant(sp, List.of(ProcedureStep.remove(BodyParts.LEFT_ARM)),
                taken::add, ProcedureCause.INJURY).validation().isValid(), "Refused after joining dead");
        sp.setHealth(sp.getMaxHealth());
        helper.assertTrue(AnatomicaApi.procedures().applyInstant(sp, List.of(ProcedureStep.remove(BodyParts.LEFT_ARM)),
                taken::add, ProcedureCause.INJURY).acknowledgeAll().apply().isValid(), "Revived by another mod");
        helper.assertTrue(taken.size() == 1, "One arm");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m61_respawnRestoresVitalPartsWithAndWithoutKeepInventory(GameTestHelper helper) {
        for (boolean keepInventory : new boolean[] {true, false}) {
            ServerPlayer sp = victim(helper, "M61Vital" + keepInventory);
            AnatomicaRuntime.body().commitBody(sp, new BodyState(BodyState.FORMAT_VERSION,
                    Map.of(CoreIds.HEART, missing(), CoreIds.LUNGS, missing(), CoreIds.LEFT_ARM, missing()),
                    Map.of(), Map.of(), 0L, 0L, Map.of(), Map.of()));
            dieWith(helper, sp, keepInventory);
            helper.assertTrue(sp.isDeadOrDying(), "Dead");

            BodyState respawn = sp.getData(BodyAttachments.BODY);
            helper.assertTrue(!respawn.parts().containsKey(CoreIds.HEART) && !respawn.parts().containsKey(CoreIds.LUNGS),
                    "keepInventory=" + keepInventory + ": heart and lungs are restored, got " + respawn.parts());
            helper.assertTrue(respawn.parts().containsKey(CoreIds.LEFT_ARM) == keepInventory,
                    "keepInventory=" + keepInventory + ": the arm follows keepInventory");
            GraceTimerTicker.tick(sp);
            helper.assertTrue(sp.getData(BodyAttachments.BODY).graceTimers().isEmpty(), "No grace timer after respawn");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m61_permanentOnAVitalPartIsRejected(GameTestHelper helper) throws Exception {
        ServerPlayer sp = victim(helper, "M61Permanent");
        CommandSourceStack source = sp.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        var dispatcher = helper.getLevel().getServer().getCommands().getDispatcher();
        helper.assertTrue(dispatcher.execute("anatomica marker add anatomica:permanent part anatomica:heart", source) == 0,
                "Spec 4.5: permanent on the heart is an error");
        helper.assertTrue(!sp.getData(BodyAttachments.BODY).parts().containsKey(CoreIds.HEART), "Nothing changed");
        helper.assertTrue(dispatcher.execute("anatomica marker add anatomica:permanent part anatomica:left_eye",
                source) == 1, "A non-vital part still accepts it");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m61_missingLungsDrownOnLand(GameTestHelper helper) {
        ServerPlayer sp = victim(helper, "M61Lungs");
        LivingBreatheEvent natural = NeoForge.EVENT_BUS.post(new LivingBreatheEvent(sp, true, 1, 4));
        helper.assertTrue(natural.canBreathe(), "Natural lungs breathe");

        AnatomicaGameTests.setPart(sp, CoreIds.LUNGS, CorePartState.MISSING);
        GraceTimerTicker.tick(sp);
        helper.assertTrue(sp.getData(BodyAttachments.BODY).graceTimers().isEmpty(), "No grace timer for lungs");
        LivingBreatheEvent noLungs = NeoForge.EVENT_BUS.post(new LivingBreatheEvent(sp, true, 1, 4));
        helper.assertTrue(!noLungs.canBreathe(), "Spec 9.14: no breathing on land");

        int air = sp.getAirSupply();
        sp.baseTick();
        helper.assertTrue(sp.getAirSupply() < air, "The air bar drains: " + air + " -> " + sp.getAirSupply());
        sp.setAirSupply(-19);
        float health = sp.getHealth();
        sp.invulnerableTime = 0;
        sp.baseTick();
        helper.assertTrue(sp.getHealth() < health, "Vanilla drowning damage once the air is gone");

        sp.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 200));
        helper.assertTrue(NeoForge.EVENT_BUS.post(new LivingBreatheEvent(sp, true, 1, 4)).canBreathe(),
                "Water Breathing counts as breathing by default");
        sp.removeEffect(MobEffects.WATER_BREATHING);
        sp.setGameMode(GameType.CREATIVE);
        helper.assertTrue(NeoForge.EVENT_BUS.post(new LivingBreatheEvent(sp, true, 1, 4)).canBreathe(),
                "Creative suspends the deficit (Spec 9.7)");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m61_removalReturnsTheInstalledItem(GameTestHelper helper) {
        ServerPlayer sp = victim(helper, "M61RoundTrip");
        ItemStack named = AnatomicaApi.items().createImplant(ResourceLocation.parse(BATTERY.toString()));
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Spare Cell"));
        // Typed NBT a consumer mod may keep on its item (Spec 15.1). Small values are the trap: JSON narrows an int 3
        // to a byte, and a UUID whose ints all fit in a byte to a byte array.
        CompoundTag data = new CompoundTag();
        data.putUUID("owner", new UUID(0L, 5L));
        data.putInt("level", 3);
        data.putBoolean("bound", true);
        named.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        Procedure install = Procedure.builder(sp).source(BENCH).sink(stack -> { })
                .step(ProcedureStep.addExtension(named, new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a"))).build();
        helper.assertTrue(AnatomicaApi.procedures().start(install, List.of()).complete().isValid(), "Installed");
        UUID instance = sp.getData(BodyAttachments.BODY).implants().keySet().iterator().next();
        // Save and load the body as the player data does.
        var saved = BodyNbtCodecs.BODY_STATE_CODEC.encodeStart(NbtOps.INSTANCE, sp.getData(BodyAttachments.BODY))
                .getOrThrow();
        sp.setData(BodyAttachments.BODY, BodyNbtCodecs.BODY_STATE_CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow());

        List<ItemStack> removed = new ArrayList<>();
        Procedure remove = Procedure.builder(sp).source(BENCH).sink(removed::add)
                .step(ProcedureStep.removeExtension(instance)).build();
        ValidationResult check = AnatomicaApi.procedures().validate(remove);
        helper.assertTrue(AnatomicaApi.procedures().start(remove, check.warnings()).complete().isValid(), "Removed");
        helper.assertTrue(removed.size() == 1 && ItemStack.isSameItemSameComponents(removed.getFirst(), named),
                "Spec 15.1: the same item comes back, got " + removed);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m61_resetRestoresANaturalBodyAndDestroysImplants(GameTestHelper helper) throws Exception {
        ServerPlayer sp = victim(helper, "M61Reset");
        UUID arm = UUID.randomUUID();
        UUID battery = UUID.randomUUID();
        Map<UUID, ImplantInstanceRecord> implants = new LinkedHashMap<>();
        implants.put(arm, new ImplantInstanceRecord(arm, CYBER_ARM, ImplantKind.REPLACEMENT, "anatomica:left_arm",
                Optional.empty(), 0L, 0L, 0L, 0.0, Map.of()));
        implants.put(battery, new ImplantInstanceRecord(battery, BATTERY, ImplantKind.EXTENSION,
                "anatomica:torso#bay_a", Optional.empty(), 0L, 0L, 500L, 0.0, Map.of()));
        AnatomicaId marker = AnatomicaId.of("anatomica_example", "oath");
        AnatomicaRuntime.body().commitBody(sp, new BodyState(BodyState.FORMAT_VERSION,
                Map.of(CoreIds.LEFT_ARM, new PartRecord(CorePartState.REPLACED, OriginRecord.SELF, Optional.of(arm),
                                Map.of()),
                        CoreIds.LEFT_EYE, new PartRecord(CorePartState.MISSING, OriginRecord.SELF, Optional.empty(),
                                Map.of(CoreIds.PERMANENT_MARKER, ""))),
                Map.of(marker, "1"), implants, 0L, 0L, Map.of(ENERGY, new PoolResourceRecord(3.0, 0L)),
                Map.of()));
        CommandSourceStack source = sp.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        var dispatcher = helper.getLevel().getServer().getCommands().getDispatcher();

        helper.assertTrue(dispatcher.execute("anatomica reset", source) == 1, "Reset runs");
        BodyState reset = sp.getData(BodyAttachments.BODY);
        helper.assertTrue(reset.implants().isEmpty(), "Every implant is destroyed: " + reset.implants().keySet());
        helper.assertTrue(reset.resources().isEmpty() && reset.graceTimers().isEmpty(), "Pools and timers cleared");
        helper.assertTrue(reset.markers().containsKey(marker), "Markers stay without --markers");
        helper.assertTrue(reset.parts().keySet().equals(java.util.Set.of(CoreIds.LEFT_EYE))
                        && reset.parts().get(CoreIds.LEFT_EYE).state() == CorePartState.NATURAL,
                "Every part natural, the eye keeps its marker: " + reset.parts());
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, sp.getBoundingBox().inflate(3.0))
                .isEmpty() && sp.getInventory().isEmpty(), "No items are returned");

        helper.assertTrue(dispatcher.execute("anatomica reset --markers", source) == 1, "Reset with markers runs");
        BodyState clean = sp.getData(BodyAttachments.BODY);
        helper.assertTrue(clean.markers().isEmpty() && clean.parts().isEmpty(), "Markers removed: " + clean);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m61_ownItemTypeKeepsItsNameAndWardCooldown(GameTestHelper helper) {
        ServerPlayer sp = victim(helper, "M61Chip");
        Item chipItem = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("anatomica_example", "guardian_chip"));
        ItemStack chip = new ItemStack(chipItem);
        chip.set(DataComponents.CUSTOM_NAME, Component.literal("Lucky"));
        helper.assertTrue(AnatomicaApi.items().implantId(chip).isPresent(), "The example item carries the component");
        SlotAddress bay = new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a");
        Procedure install = Procedure.builder(sp).source(BENCH).sink(stack -> { })
                .step(ProcedureStep.addExtension(chip, bay)).build();
        helper.assertTrue(AnatomicaApi.procedures().start(install, List.of()).complete().isValid(), "Installed");

        sp.hurt(sp.damageSources().generic(), Float.MAX_VALUE);
        helper.assertTrue(sp.isAlive(), "The ward saves once");
        UUID instance = sp.getData(BodyAttachments.BODY).implants().keySet().iterator().next();
        List<ItemStack> removed = new ArrayList<>();
        Procedure remove = Procedure.builder(sp).source(BENCH).sink(removed::add)
                .step(ProcedureStep.removeExtension(instance)).build();
        helper.assertTrue(AnatomicaApi.procedures().start(remove, List.of()).complete().isValid(), "Removed");
        helper.assertTrue(removed.size() == 1 && removed.getFirst().is(chipItem)
                        && "Lucky".equals(removed.getFirst().getHoverName().getString()),
                "Spec 15.1: removal returns the consumer's own item with its name, got " + removed);

        Procedure reinstall = Procedure.builder(sp).source(BENCH).sink(stack -> { })
                .step(ProcedureStep.addExtension(removed.getFirst(), bay)).build();
        helper.assertTrue(AnatomicaApi.procedures().start(reinstall, List.of()).complete().isValid(), "Reinstalled");
        sp.invulnerableTime = 0;
        sp.setHealth(sp.getMaxHealth());
        sp.hurt(sp.damageSources().generic(), Float.MAX_VALUE);
        helper.assertTrue(sp.isDeadOrDying(), "The cooldown travelled with the item: no second save");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m61_ownerClientViewShowsPools(GameTestHelper helper) {
        ServerPlayer sp = victim(helper, "pools");
        long now = RuntimeClocks.worldTime(sp.server);
        BodyState state = sp.getData(BodyAttachments.BODY)
                .withResources(Map.of(ENERGY, new PoolResourceRecord(5.0, now)));
        sp.setData(BodyAttachments.BODY, state);

        // What a dedicated-server client holds: both payloads through their real wire codecs.
        var packBuf = io.netty.buffer.Unpooled.buffer();
        BodyStreamCodecs.DATAPACK_STREAM_CODEC.encode(packBuf, AnatomicaRuntime.body().serverDataPack());
        AnatomicaDataPack clientPack = BodyStreamCodecs.DATAPACK_STREAM_CODEC.decode(packBuf);
        var bodyBuf = io.netty.buffer.Unpooled.buffer();
        AnatomicaNetwork.SyncOwnerBodyPayload.STREAM_CODEC.encode(bodyBuf, AnatomicaNetwork.ownerBodyPayload(sp, state));
        AnatomicaNetwork.SyncOwnerBodyPayload received = AnatomicaNetwork.SyncOwnerBodyPayload.STREAM_CODEC.decode(bodyBuf);
        BodyState clientState = received.state();

        long later = now + 100L;
        BodyView client = BodyApiImpl.fullView(BodyEvaluator.evaluate(clientState, clientPack, sp.getUUID()),
                clientState.implants().values(), clientPack,
                BodyApiImpl.RuntimeInputs.client(clientState, BodyClock.fixed(later, 0L), received.resources()));
        helper.assertTrue(client.resources().get(IdConvert.toMc(ENERGY)) instanceof ResourceView.Pool pool
                        && pool.max() == 20.0 && Math.abs(pool.current() - 7.0) < 1e-9,
                "Spec 13.1: the owner's client view carries pools for the HUD, extrapolated at the regen rate"
                        + " (5 + 100 x 0.02 = 7 of 20), got " + client.resources());
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void m61_storedItemOfAnotherImplantFallsBackToTheInstalledOne(GameTestHelper helper) {
        ServerPlayer sp = victim(helper, "mismatch");
        SlotAddress bay = new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a");
        ItemStack battery = AnatomicaApi.items().createImplant(IdConvert.toMc(BATTERY));
        Procedure install = Procedure.builder(sp).source(BENCH).sink(stack -> { })
                .step(ProcedureStep.addExtension(battery, bay)).build();
        helper.assertTrue(AnatomicaApi.procedures().start(install, List.of()).complete().isValid(), "Installed");

        // The stored item now names another implant, as after a consumer update changed its item's default component.
        BodyState body = sp.getData(BodyAttachments.BODY);
        ImplantInstanceRecord inst = body.implants().values().iterator().next();
        ItemStack other = ItemServiceImpl.INSTANCE.createImplant(IdConvert.toMc(CYBER_ARM));
        sp.setData(BodyAttachments.BODY, body.withImplant(
                inst.withStoredItem(StoredItems.store(other, sp.registryAccess()))));

        List<ItemStack> removed = new ArrayList<>();
        Procedure remove = Procedure.builder(sp).source(BENCH).sink(removed::add)
                .step(ProcedureStep.removeExtension(inst.instanceId())).build();
        helper.assertTrue(AnatomicaApi.procedures().start(remove, List.of()).complete().isValid(), "Removed");
        helper.assertTrue(removed.size() == 1
                        && AnatomicaApi.items().implantId(removed.getFirst()).equals(Optional.of(IdConvert.toMc(BATTERY))),
                "Spec 15.1: removal returns the installed implant, got " + removed);
        helper.succeed();
    }
}
