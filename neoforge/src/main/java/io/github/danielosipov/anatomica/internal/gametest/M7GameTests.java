package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.TestTool.patient;
import static io.github.danielosipov.anatomica.internal.gametest.TestTool.withTool;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSource;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.death.OnDeath;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.effect.EffectPlan;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.runtime.EffectReconciler;
import io.github.danielosipov.anatomica.internal.runtime.RequirementBridge;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.Locale;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** M7: {@code on_incoming_damage} with Vanilla predicate requirements, scaled stacking, Spike 14 cost. */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class M7GameTests {
    private static final ResourceLocation PLATING =
            ResourceLocation.fromNamespaceAndPath("anatomica_example", "reflex_plating");
    private static final float HIT = 4.0F;
    private static final int WARMUP = 1_000;
    private static final int PREDICATE_RUNS = 20_000;
    private static final int PLAN_RUNS = 2_000;
    private static final ProcedureItemSource BENCH = new ProcedureItemSource() {
        @Override
        public boolean has(ItemStack expected) {
            return true;
        }

        @Override
        public void take(ItemStack expected) {
        }
    };

    private M7GameTests() {}

    private static ValidationResult installPlating(ServerPlayer sp, String bay) {
        Procedure op = Procedure.builder(sp).source(BENCH).sink(AnatomicaApi.procedures().inventorySink(sp))
                .step(ProcedureStep.addExtension(AnatomicaApi.items().createImplant(PLATING),
                        new SlotAddress.PartSlot(BodyParts.TORSO, bay)))
                .build();
        ValidationResult check = AnatomicaApi.procedures().validate(op);
        return check.isValid() ? AnatomicaApi.procedures().start(op, check.warnings()).complete() : check;
    }

    /** A fresh projectile hit from {@code shooter} past invulnerability frames; returns the health lost. */
    private static float shoot(ServerPlayer sp, Zombie shooter) {
        sp.invulnerableTime = 0;
        float before = sp.getHealth();
        sp.hurt(sp.damageSources().mobProjectile(shooter, shooter), HIT);
        return before - sp.getHealth();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m7_platingNeedsCrouchScalesAndReflects(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M7Plating");
        Zombie shooter = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
        helper.assertTrue(installPlating(sp, "bay_a").isValid(), "Plating installs");

        float standing = shoot(sp, shooter);
        helper.assertTrue(standing == HIT, "The predicate requirement fails while standing: lost " + standing);
        helper.assertTrue(shooter.getHealth() == shooter.getMaxHealth(), "No reflect while the requirement fails");

        sp.setPose(Pose.CROUCHING);
        float crouched = shoot(sp, shooter);
        helper.assertTrue(crouched == HIT * 0.5F, "Level 1 halves the hit: lost " + crouched);
        helper.assertTrue(shooter.getHealth() < shooter.getMaxHealth(), "Reflect hurt the shooter");

        sp.invulnerableTime = 0;
        float before = sp.getHealth();
        sp.hurt(sp.damageSources().generic(), HIT);
        helper.assertTrue(before - sp.getHealth() == HIT, "Non-projectile damage passes the filter untouched");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m7_scaledStackingCountsCopiesOnce(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M7Stack");
        Zombie shooter = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
        helper.assertTrue(installPlating(sp, "bay_a").isValid(), "First plating");
        helper.assertTrue(installPlating(sp, "bay_b").isValid(), "Second plating");
        sp.setPose(Pose.CROUCHING);
        float lost = shoot(sp, shooter);
        helper.assertTrue(lost == HIT * 0.25F, "Level 2 quarters the hit once (not 0.25 twice): lost " + lost);
        helper.succeed();
    }

    /** The results of a hit always apply, its actions and reflect only if the hit gets past invulnerability frames. */
    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m7_invulnerabilityFramesHoldBackActionsAndReflect(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M7Frames");
        Zombie shooter = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
        withTool(sp, OnDeath.DEFAULT, """
                {"h":{"type":"anatomica:on_incoming_damage","reflect":0.5,
                  "actions":{"count":{"type":"anatomica:air","amount":-10}}}}""", () -> {
            int air = sp.getAirSupply();
            sp.invulnerableTime = 20;
            sp.lastHurt = HIT;
            sp.hurt(sp.damageSources().mobProjectile(shooter, shooter), HIT);
            helper.assertTrue(sp.getAirSupply() == air, "An ignored hit runs no action");
            helper.assertTrue(shooter.getHealth() == shooter.getMaxHealth(), "An ignored hit reflects nothing");

            sp.hurt(sp.damageSources().mobProjectile(shooter, shooter), HIT + 1.0F);
            helper.assertTrue(sp.getAirSupply() == air - 10, "A stronger hit gets through: " + sp.getAirSupply());
            helper.assertTrue(shooter.getHealth() < shooter.getMaxHealth(), "It reflects");
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m7_aCancelledHitStillReflects(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M7Cancel");
        Zombie shooter = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
        withTool(sp, OnDeath.DEFAULT, """
                {"h":{"type":"anatomica:on_incoming_damage","cancel":true,"reflect":0.5}}""", () -> {
            float lost = shoot(sp, shooter);
            helper.assertTrue(lost == 0.0F, "The hit is cancelled: lost " + lost);
            helper.assertTrue(shooter.getHealth() < shooter.getMaxHealth(), "The shooter is hurt");
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m7_actionsChangeTheHolder(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M7Actions");
        withTool(sp, OnDeath.DEFAULT, """
                {"j":{"type":"anatomica:on_jump","actions":{
                   "heal":{"type":"anatomica:heal","amount":3},
                   "air":{"type":"anatomica:air","amount":30,"mode":"set"},
                   "food":{"type":"anatomica:food","hunger":2,"saturation":0.5,"exhaustion":0},
                   "push":{"type":"anatomica:impulse","vector":[0,0.5,1],"relative_to":"look","scale":2},
                   "fire":{"type":"anatomica:ignite","duration":3}}}}""", () -> {
            sp.setHealth(10.0F);
            sp.getFoodData().setFoodLevel(10);
            sp.getFoodData().setSaturation(0.0F);
            sp.setDeltaMovement(Vec3.ZERO);
            sp.setYRot(90.0F);
            sp.clearFire();
            NeoForge.EVENT_BUS.post(new LivingEvent.LivingJumpEvent(sp));

            helper.assertTrue(sp.getHealth() == 13.0F, "heal: " + sp.getHealth());
            helper.assertTrue(sp.getAirSupply() == 30, "air: " + sp.getAirSupply());
            helper.assertTrue(sp.getFoodData().getFoodLevel() == 12, "hunger: " + sp.getFoodData().getFoodLevel());
            helper.assertTrue(sp.getFoodData().getSaturationLevel() > 0.0F, "saturation");
            helper.assertTrue(sp.getDeltaMovement().distanceTo(new Vec3(-2.0, 1.0, 0.0)) < 1.0E-3,
                    "Yaw 90 looks to -x: " + sp.getDeltaMovement());
            helper.assertTrue(sp.hurtMarked, "The client is told about the new velocity");
            helper.assertTrue(sp.getRemainingFireTicks() == 60, "ignite: " + sp.getRemainingFireTicks());
        });
        helper.succeed();
    }

    /** {@code on_respawn} runs on the respawned player after a death, but not on the way out of the End. */
    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m7_onRespawnRunsAfterADeathOnly(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M7Respawn");
        withTool(sp, OnDeath.DEFAULT, """
                {"r":{"type":"anatomica:on_respawn","actions":{"luck":{"type":"anatomica:apply_mob_effect",
                   "effect":"minecraft:luck","duration":200}}}}""", () -> {
            var players = sp.server.getPlayerList();
            ServerPlayer fromEnd = players.respawn(sp, true, Entity.RemovalReason.CHANGED_DIMENSION);
            helper.assertTrue(!fromEnd.hasEffect(MobEffects.LUCK), "Leaving the End is no respawn");
            helper.assertTrue(AnatomicaApi.body(fromEnd).orElseThrow().implants().size() == 1, "The body moves along");

            GameRules.BooleanValue rule = helper.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
            boolean before = rule.get();
            rule.set(true, sp.server);
            ServerPlayer respawned;
            try {
                fromEnd.hurt(fromEnd.damageSources().genericKill(), Float.MAX_VALUE);
                helper.assertTrue(fromEnd.isDeadOrDying(), "Dead");
                respawned = players.respawn(fromEnd, false, Entity.RemovalReason.KILLED);
            } finally {
                rule.set(before, sp.server);
            }
            helper.assertTrue(respawned.hasEffect(MobEffects.LUCK), "on_respawn ran on the new player");
            players.remove(respawned);
        });
        helper.succeed();
    }

    /** Extra damage from {@code on_attack} is no new attack, even if it is stronger than the hit that caused it. */
    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m7_damageFromOnAttackDoesNotTriggerItAgain(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M7Attack");
        Zombie victim = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
        withTool(sp, OnDeath.DEFAULT, """
                {"h":{"type":"anatomica:on_attack","actions":{
                   "extra":{"type":"anatomica:damage","amount":8,"damage_type":"minecraft:generic","target":"target"},
                   "count":{"type":"anatomica:air","amount":-10}}}}""", () -> {
            int air = sp.getAirSupply();
            victim.hurt(sp.damageSources().playerAttack(sp), HIT);
            helper.assertTrue(victim.getMaxHealth() - victim.getHealth() > HIT, "The extra damage lands");
            helper.assertTrue(air - sp.getAirSupply() == 10, "One attack, one run: " + (air - sp.getAirSupply()) / 10);

            victim.invulnerableTime = 0;
            victim.hurt(sp.damageSources().playerAttack(sp), 1.0F);
            helper.assertTrue(air - sp.getAirSupply() == 20, "The next attack triggers it again");
        });
        helper.succeed();
    }

    /** Damage that a damage hook deals to its own holder is not answered by that hook again. */
    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m7_damageHooksDoNotAnswerTheirOwnDamage(GameTestHelper helper) {
        for (String hook : new String[] {"on_incoming_damage", "on_damage_taken"}) {
            ServerPlayer sp = patient(helper, "M7Own" + hook.length());
            withTool(sp, OnDeath.DEFAULT, """
                    {"h":{"type":"anatomica:%s","actions":{
                       "count":{"type":"anatomica:air","amount":-10},
                       "recoil":{"type":"anatomica:damage","amount":6,"damage_type":"minecraft:generic"}}}}"""
                    .formatted(hook), () -> {
                int air = sp.getAirSupply();
                sp.hurt(sp.damageSources().generic(), HIT);
                helper.assertTrue(air - sp.getAirSupply() == 10, hook + " ran " + (air - sp.getAirSupply()) / 10 + " times");
                helper.assertTrue(sp.isAlive(), hook + ": the holder survives");
            });
        }
        helper.succeed();
    }

    /** Two holders whose hooks hit back do not answer each other forever. */
    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m7_twoHoldersThatHitBackEnd(GameTestHelper helper) {
        ServerPlayer first = patient(helper, "M7BackA");
        ServerPlayer second = patient(helper, "M7BackB");
        String hitBack = """
                {"h":{"type":"anatomica:on_incoming_damage","actions":{
                   "count":{"type":"anatomica:air","amount":-10},
                   "back":{"type":"anatomica:damage","amount":1,"damage_type":"minecraft:generic","target":"attacker"}}}}""";
        withTool(first, OnDeath.DEFAULT, hitBack, () -> withTool(second, OnDeath.DEFAULT, hitBack, () -> {
            int air = first.getAirSupply();
            boolean pvp = first.server.isPvpAllowed();
            first.server.setPvpAllowed(true);
            try {
                first.hurt(first.damageSources().playerAttack(second), HIT);
            } finally {
                first.server.setPvpAllowed(pvp);
            }
            helper.assertTrue(air - first.getAirSupply() == 10, "Ran " + (air - first.getAirSupply()) / 10 + " times");
            helper.assertTrue(second.getHealth() < second.getMaxHealth(), "The attacker is hit back");
            helper.assertTrue(first.isAlive() && second.isAlive(), "Both survive");
        }));
        helper.succeed();
    }

    /** Spike 14: the cost of one Vanilla predicate requirement and of a plan rebuild with requirements. */
    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 200)
    public static void spike14_requirementCost(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M7Cost");
        helper.assertTrue(installPlating(sp, "bay_a").isValid(), "Plating installs");
        sp.setPose(Pose.CROUCHING);
        AnatomicaDataPack pack = AnatomicaRuntime.body().serverDataPack();
        BodyState state = sp.getData(BodyAttachments.BODY);
        EvaluatedBody evaluated = BodyEvaluator.evaluate(state, pack, sp.getUUID());
        EffectPlan.HookSource hook = EffectReconciler.plan(sp).hooks(EffectBlock.HookKind.INCOMING_DAMAGE).getFirst();
        boolean passed = true;
        for (int i = 0; i < WARMUP; i++) {
            passed &= hook.requirements().test(evaluated, state, pack, hook.implantId(), RequirementBridge.env(sp));
        }
        long start = System.nanoTime();
        for (int i = 0; i < PREDICATE_RUNS; i++) {
            passed &= hook.requirements().test(evaluated, state, pack, hook.implantId(), RequirementBridge.env(sp));
        }
        double predicateNanos = (System.nanoTime() - start) / (double) PREDICATE_RUNS;
        helper.assertTrue(passed, "Crouching passes the predicate");

        start = System.nanoTime();
        for (int i = 0; i < PLAN_RUNS; i++) {
            EffectReconciler.recheckRequirements(sp);
            EffectReconciler.plan(sp);
        }
        double planMicros = (System.nanoTime() - start) / (double) PLAN_RUNS / 1_000.0;
        AnatomicaMod.LOGGER.info(String.format(Locale.ROOT,
                "Spike 14: predicate requirement %.0f ns/test, plan rebuild %.1f us", predicateNanos, planMicros));
        helper.succeed();
    }
}
