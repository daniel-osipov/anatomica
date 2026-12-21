package io.github.danielosipov.anatomica.internal.gametest;

import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.FunctionChangeEvent;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.body.InactiveReasons;
import io.github.danielosipov.anatomica.api.death.DeathRouting;
import io.github.danielosipov.anatomica.api.death.ImplantDeathEvent;
import io.github.danielosipov.anatomica.api.mob.MobBodyAssignEvent;
import io.github.danielosipov.anatomica.api.mob.MobLoadout;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.runtime.ActivationResult;
import io.github.danielosipov.anatomica.api.runtime.ResourceView;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import io.github.danielosipov.anatomica.core.loadout.ImplantEntry;
import io.github.danielosipov.anatomica.core.loadout.MobLoadoutDefinition;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** M10a: mob bodies on the server: spawn loadouts, effects, conversion, drops and commands (Spec 4.1, Spike 17). */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class M10GameTests {
    private static final ResourceLocation ENERGY = ex("energy");
    private static final MobLoadoutDefinition ARM = loadout("arm", Set.of(), "cyber_arm");
    private static final MobLoadoutDefinition CHIP = loadout("chip", Set.of(), "guardian_chip");

    private M10GameTests() {}

    private static ResourceLocation ex(String path) {
        return ResourceLocation.fromNamespaceAndPath("anatomica_example", path);
    }

    /** A loadout every zombie gets, with the given implants in the first place they fit. */
    private static MobLoadoutDefinition loadout(String name, Set<String> spawnTypes, String... implants) {
        return new MobLoadoutDefinition(AnatomicaId.of("gametest", name), List.of("minecraft:zombie"), 1.0, spawnTypes,
                List.of(new MobLoadoutDefinition.LoadoutSet(1, Set.of(), Arrays.stream(implants)
                        .map(id -> new MobLoadoutDefinition.Candidate(new ImplantEntry(AnatomicaId.of("anatomica_example", id),
                                Optional.empty(), Optional.empty(), Optional.empty()), 1.0)).toList())),
                new JsonObject());
    }

    /** Runs {@code test} with only these loadouts loaded. It must finish within the call: other tests share the data. */
    private static void withLoadouts(List<MobLoadoutDefinition> loadouts, Runnable test) {
        AnatomicaDataPack before = AnatomicaRuntime.body().serverDataPack();
        Map<AnatomicaId, MobLoadoutDefinition> map = new LinkedHashMap<>();
        loadouts.forEach(def -> map.put(def.id(), def));
        AnatomicaRuntime.body().setServerDataPack(before.with(DatapackSections.MOB_LOADOUTS, map));
        try {
            test.run();
        } finally {
            AnatomicaRuntime.body().setServerDataPack(before);
        }
    }

    private static <E extends Event> void listening(Class<E> type, Consumer<E> listener, Runnable test) {
        NeoForge.EVENT_BUS.addListener(type, listener);
        try {
            test.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    /** An adult zombie that went through a real spawn but has not ticked yet. */
    private static Zombie spawned(GameTestHelper helper, MobSpawnType type) {
        Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
        zombie.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        EventHooks.finalizeMobSpawn(zombie, helper.getLevel(),
                helper.getLevel().getCurrentDifficultyAt(zombie.blockPosition()), type, null);
        zombie.setBaby(false);
        zombie.setNoAi(true);
        helper.getLevel().addFreshEntity(zombie);
        return zombie;
    }

    private static Zombie plain(GameTestHelper helper) {
        return helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 1, 2);
    }

    private static Zombie with(GameTestHelper helper, String... implants) {
        Zombie zombie = plain(helper);
        MobLoadout.Builder loadout = MobLoadout.builder();
        for (String implant : implants) {
            loadout.implant(MobLoadout.Implant.of(ex(implant)));
        }
        helper.assertTrue(AnatomicaApi.mobBodies().assign(zombie, loadout.build()), "Assigned");
        return zombie;
    }

    private static void tick(Entity entity) {
        EventHooks.fireEntityTickPre(entity);
        EventHooks.fireEntityTickPost(entity);
    }

    private static BodyView body(Entity entity) {
        return AnatomicaApi.body(entity).orElseThrow();
    }

    private static List<String> implants(Entity entity) {
        return body(entity).implants().stream().map(i -> i.implantId().getPath()).sorted().toList();
    }

    private static ImplantInstance only(Entity entity, String path) {
        return body(entity).implants().stream().filter(i -> i.implantId().equals(ex(path))).findFirst().orElseThrow();
    }

    private static double energy(Entity entity) {
        return ((ResourceView.Pool) body(entity).resources().get(ENERGY)).current();
    }

    private static long modifiers(LivingEntity entity) {
        return entity.getAttribute(Attributes.ATTACK_DAMAGE).getModifiers().stream()
                .filter(m -> m.id().getNamespace().equals(AnatomicaMod.MOD_ID)).count();
    }

    private static boolean untouched(Entity entity) {
        return !entity.hasData(BodyAttachments.BODY) && !entity.hasData(BodyAttachments.PENDING_LOADOUT)
                && AnatomicaApi.body(entity).isEmpty();
    }

    static Zombie reloaded(GameTestHelper helper, Zombie zombie) {
        CompoundTag saved = new CompoundTag();
        helper.assertTrue(zombie.save(saved), "Saved");
        zombie.discard();
        Zombie loaded = (Zombie) EntityType.create(saved, helper.getLevel()).orElseThrow();
        helper.getLevel().addFreshEntity(loaded);
        return loaded;
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10_spawnRollsOnceAndTheBodyIsSaved(GameTestHelper helper) {
        withLoadouts(List.of(ARM), () -> {
            Zombie zombie = spawned(helper, MobSpawnType.NATURAL);
            helper.assertTrue(zombie.hasData(BodyAttachments.PENDING_LOADOUT) && !zombie.hasData(BodyAttachments.BODY),
                    "The spawn only marks");
            zombie = reloaded(helper, zombie);
            helper.assertTrue(zombie.hasData(BodyAttachments.PENDING_LOADOUT), "The mark is saved");
            tick(zombie);
            UUID arm = only(zombie, "cyber_arm").instanceId();
            helper.assertTrue(!zombie.hasData(BodyAttachments.PENDING_LOADOUT) && modifiers(zombie) == 1, "Rolled");

            tick(zombie);
            zombie = reloaded(helper, zombie);
            helper.assertTrue(modifiers(zombie) == 0, "Modifiers are transient");
            tick(zombie);
            helper.assertTrue(implants(zombie).equals(List.of("cyber_arm"))
                    && only(zombie, "cyber_arm").instanceId().equals(arm), "The same body, not a second roll");
            helper.assertTrue(modifiers(zombie) == 1, "Effects are back with the first tick");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10_mobsWithoutALoadoutStayUntouched(GameTestHelper helper) {
        withLoadouts(List.of(loadout("spawner", Set.of("spawner"), "cyber_arm")), () -> {
            Zombie natural = spawned(helper, MobSpawnType.NATURAL);
            tick(natural);
            natural.hurt(natural.damageSources().generic(), 1.0F);
            helper.assertTrue(untouched(natural), "spawn_types does not match");
            Zombie caged = spawned(helper, MobSpawnType.SPAWNER);
            tick(caged);
            helper.assertTrue(implants(caged).equals(List.of("cyber_arm")), "spawn_types matches");
            Zombie existing = plain(helper);
            tick(existing);
            helper.assertTrue(untouched(existing), "Only a spawn rolls");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10_loadoutsCombine(GameTestHelper helper) {
        withLoadouts(List.of(ARM, CHIP, loadout("crowd", Set.of(), "volatile_core", "battery")), () -> {
            Zombie zombie = spawned(helper, MobSpawnType.NATURAL);
            tick(zombie);
            helper.assertTrue(implants(zombie).equals(List.of("cyber_arm", "guardian_chip", "volatile_core")),
                    "Two torso bays, so the battery is left out: " + implants(zombie));
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10_assignEventCancelsAndChanges(GameTestHelper helper) {
        withLoadouts(List.of(ARM), () -> {
            Zombie canceled = spawned(helper, MobSpawnType.NATURAL);
            listening(MobBodyAssignEvent.class, e -> e.setCanceled(true), () -> tick(canceled));
            tick(canceled);
            helper.assertTrue(untouched(canceled), "Canceled for good");

            Zombie changed = spawned(helper, MobSpawnType.NATURAL);
            listening(MobBodyAssignEvent.class, e -> {
                helper.assertTrue(e.mob() == changed && e.spawnType().equals(Optional.of(MobSpawnType.NATURAL)), "Event");
                e.setLoadout(e.loadout().toBuilder().missing(BodyParts.LEFT_LEG).build());
            }, () -> tick(changed));
            helper.assertTrue(body(changed).part(BodyParts.LEFT_LEG).orElseThrow().isMissing()
                    && implants(changed).equals(List.of("cyber_arm")), "Added to the loadout");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10_hooksRunAndDeficitsDoNot(GameTestHelper helper) {
        Zombie zombie = with(helper, "guardian_chip");
        zombie.hurt(zombie.damageSources().generic(), Float.MAX_VALUE);
        helper.assertTrue(zombie.isAlive() && zombie.getHealth() == 4.0F, "prevent_death works: " + zombie.getHealth());

        Zombie adrenaline = with(helper, "secondary_heart");
        for (int i = 0; i < 100 && !adrenaline.hasEffect(MobEffects.ABSORPTION); i++) { // chance 0.2 per hit
            adrenaline.invulnerableTime = 0;
            adrenaline.setHealth(adrenaline.getMaxHealth());
            adrenaline.hurt(adrenaline.damageSources().generic(), 1.0F);
        }
        helper.assertTrue(adrenaline.hasEffect(MobEffects.ABSORPTION), "on_damage_taken works");

        Zombie heartless = plain(helper);
        AnatomicaApi.mobBodies().assign(heartless, MobLoadout.builder().missing(BodyParts.HEART)
                .missing(BodyParts.LEFT_LEG).missing(BodyParts.RIGHT_LEG).build());
        for (int i = 0; i < 5; i++) {
            tick(heartless);
        }
        helper.assertTrue(heartless.getData(BodyAttachments.BODY).graceTimers().isEmpty(), "No grace timer");
        helper.assertTrue(heartless.getAttribute(Attributes.MOVEMENT_SPEED).getModifiers().stream()
                .noneMatch(m -> m.id().getNamespace().equals(AnatomicaMod.MOD_ID)), "No deficit modifier");
        helper.assertTrue(heartless.isAlive(), "Alive without a heart");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void m10_upkeepDrainsAndNothingIsFree(GameTestHelper helper) {
        Zombie zombie = with(helper, "pulse_heart");
        double start = energy(zombie);
        helper.assertTrue(start > 0.0 && only(zombie, "pulse_heart").active(), "Starts full: " + start);
        helper.runAfterDelay(10, () -> {
            double now = energy(zombie);
            helper.assertTrue(now < start, "Upkeep drains: " + now);
            AnatomicaApi.runtime().setResource(zombie, ENERGY, 0.0);
            helper.assertTrue(only(zombie, "pulse_heart").inactiveReasons().contains(InactiveReasons.UNPOWERED), "Unpowered");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10_playerOnlyFeaturesAreRefused(GameTestHelper helper) {
        Zombie zombie = with(helper, "cyber_arm");
        UUID arm = only(zombie, "cyber_arm").instanceId();
        helper.assertTrue(AnatomicaApi.runtime().activateAbility(zombie, arm, ex("overdrive"))
                == ActivationResult.UNKNOWN_INSTANCE, "Ability");
        Procedure procedure = Procedure.builder(zombie).source(M9GameTests.BENCH).sink(stack -> { })
                .step(ProcedureStep.remove(BodyParts.LEFT_ARM)).build();
        helper.assertTrue(!AnatomicaApi.procedures().validate(procedure).isValid(), "Procedure");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10_aMobThatDiesWhileItGetsItsBodyStaysDead(GameTestHelper helper) {
        Zombie killed = with(helper, "cyber_arm");
        MobLoadout heartless = MobLoadout.builder().missing(BodyParts.HEART).build();
        listening(FunctionChangeEvent.class, e -> killed.hurt(killed.damageSources().genericKill(), Float.MAX_VALUE),
                () -> AnatomicaApi.mobBodies().assign(killed, heartless));
        helper.assertTrue(killed.isDeadOrDying(), "Dead, not revived: " + killed.getHealth());

        Zombie wounded = with(helper, "cyber_arm");
        listening(FunctionChangeEvent.class, e -> wounded.setHealth(5.0F),
                () -> AnatomicaApi.mobBodies().assign(wounded, heartless));
        helper.assertTrue(wounded.getHealth() == 5.0F, "Not healed: " + wounded.getHealth());
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10_aMobOutsideTheLevelLeavesNothingBehind(GameTestHelper helper) {
        Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
        AnatomicaApi.mobBodies().assign(zombie, MobLoadout.builder().missing(BodyParts.LEFT_LEG).build());
        // A remembered body would be compared with the next one. It would also stay forever if the mob never joins.
        listening(FunctionChangeEvent.class, e -> helper.assertTrue(e.holder() != zombie, "The first body is remembered"),
                () -> AnatomicaApi.mobBodies().assign(zombie, MobLoadout.builder().missing(BodyParts.HEART).build()));

        MobLoadout arm = MobLoadout.builder().implant(MobLoadout.Implant.of(ex("cyber_arm"))).build();
        AnatomicaApi.mobBodies().assign(zombie, arm);
        zombie.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        helper.getLevel().addFreshEntity(zombie);
        tick(zombie);
        helper.assertTrue(implants(zombie).equals(List.of("cyber_arm")) && modifiers(zombie) == 1, "Works once it joined");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10_conversionKeepsTheBody(GameTestHelper helper) {
        Zombie zombie = with(helper, "cyber_arm");
        UUID arm = only(zombie, "cyber_arm").instanceId();
        Mob drowned = zombie.convertTo(EntityType.DROWNED, true);
        EventHooks.onLivingConvert(zombie, drowned);
        helper.assertTrue(only(drowned, "cyber_arm").instanceId().equals(arm) && modifiers(drowned) == 1, "Kept");

        Zombie other = with(helper, "cyber_arm");
        Mob pig = other.convertTo(EntityType.PIG, true);
        EventHooks.onLivingConvert(other, pig);
        helper.assertTrue(untouched(pig), "A pig cannot have it");
        helper.succeed();
    }

    private static List<String> drops(GameTestHelper helper, LivingEntity mob) {
        AABB around = new AABB(mob.blockPosition()).inflate(2.0);
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, around).forEach(Entity::discard);
        mob.hurt(mob.damageSources().genericKill(), Float.MAX_VALUE);
        helper.assertTrue(mob.isDeadOrDying(), "Dead");
        List<ItemEntity> items = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around);
        List<String> found = items.stream().map(ItemEntity::getItem).map(AnatomicaApi.items()::implantId)
                .flatMap(Optional::stream).map(ResourceLocation::getPath).sorted().toList();
        items.forEach(Entity::discard);
        return found;
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10_implantsJoinTheLoot(GameTestHelper helper) {
        helper.assertTrue(drops(helper, with(helper, "cyber_arm", "volatile_core", "battery"))
                .equals(List.of("battery", "cyber_arm")), "on_death decides: the core is destroyed");
        helper.assertTrue(drops(helper, with(helper, "overclock_chip")).isEmpty(), "\"mob\" has the last word on a mob");

        listening(ImplantDeathEvent.class, e -> {
            e.setRouting(DeathRouting.DESTROY);
            e.addPartialDrop(AnatomicaApi.items().createImplant(ex("heart_seed")));
        }, () -> helper.assertTrue(drops(helper, with(helper, "cyber_arm")).equals(List.of("heart_seed")), "The event decides"));

        GameRules.BooleanValue loot = helper.getLevel().getGameRules().getRule(GameRules.RULE_DOMOBLOOT);
        loot.set(false, helper.getLevel().getServer());
        try {
            helper.assertTrue(drops(helper, with(helper, "cyber_arm")).isEmpty(), "doMobLoot off");
        } finally {
            loot.set(true, helper.getLevel().getServer());
        }
        helper.succeed();
    }

    private static int run(GameTestHelper helper, String command) throws CommandSyntaxException {
        CommandSourceStack source = helper.getLevel().getServer().createCommandSourceStack().withSuppressedOutput();
        return helper.getLevel().getServer().getCommands().getDispatcher().execute(command, source);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10_commands(GameTestHelper helper) throws CommandSyntaxException {
        Zombie zombie = plain(helper);
        Mob pig = helper.spawnWithNoFreeWill(EntityType.PIG, 1, 1, 1);
        helper.assertTrue(run(helper, "anatomica mob assign " + zombie.getUUID() + " anatomica_example:cyber_zombie") == 1,
                "Assign");
        helper.assertTrue(run(helper, "anatomica mob assign " + pig.getUUID() + " anatomica_example:cyber_zombie") == 0,
                "A pig is skipped");
        helper.assertTrue(run(helper, "anatomica inspect " + zombie.getUUID()) == 1, "Inspect");
        helper.assertTrue(run(helper, "anatomica data dump mob_loadout anatomica_example:cyber_zombie") == 1, "Dump");
        helper.assertTrue(run(helper, "anatomica mob clear " + zombie.getUUID()) == 1 && untouched(zombie), "Clear");
        try {
            run(helper, "anatomica inspect " + zombie.getUUID());
        } catch (CommandSyntaxException expected) {
            helper.succeed();
            return;
        }
        helper.fail("Inspecting a mob without a body must fail");
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10_clearTakesEverythingOff(GameTestHelper helper) {
        Zombie zombie = with(helper, "cyber_arm");
        helper.assertTrue(modifiers(zombie) == 1, "Modifier on");
        AnatomicaApi.mobBodies().clear(zombie);
        tick(zombie);
        helper.assertTrue(modifiers(zombie) == 0 && untouched(zombie), "Modifier off, and the body does not come back");
        helper.assertTrue(drops(helper, zombie).isEmpty(), "Nothing to drop");
        helper.succeed();
    }
}
