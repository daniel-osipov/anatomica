package io.github.danielosipov.anatomica.internal.gametest;

import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.mob.MobLoadout;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.network.AnatomicaNetwork.SyncAppearancePayload;
import io.github.danielosipov.anatomica.internal.network.BodySyncEvents;
import io.github.danielosipov.anatomica.internal.runtime.RequirementBridge;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeTicker;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** M10b, server side: other players learn what a mob looks like, and a legless mob is shorter (Spec 10, 15.2). */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class M10bGameTests {
    private static final MobLoadout LEGLESS =
            MobLoadout.builder().missing(BodyParts.LEFT_LEG).missing(BodyParts.RIGHT_LEG).build();
    private static final AnatomicaId CLOAK = AnatomicaId.of("anatomica_test", "cloak");
    private static final float ZOMBIE_HEIGHT = 1.95F;
    private static final float LEGLESS_FACTOR = 0.625F;

    private M10bGameTests() {}

    private static Zombie zombie(GameTestHelper helper) {
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 1, 2);
        zombie.setBaby(false);
        return zombie;
    }

    private static void startTracking(ServerPlayer watcher, Entity target) {
        BodySyncEvents.onStartTracking(new PlayerEvent.StartTracking(watcher, target));
    }

    private static void assertHeight(GameTestHelper helper, Entity entity, float expected, String message) {
        float height = entity.getBbHeight();
        helper.assertTrue(Math.abs(height - expected) < 1.0E-4F && entity.getEyeHeight() < height,
                message + ": " + height + ", eyes at " + entity.getEyeHeight() + ", expected " + expected);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10b_watchersSeeTheMobsBody(GameTestHelper helper) {
        List<SyncAppearancePayload> seen = new ArrayList<>();
        ServerPlayer watcher = M9GameTests.watcher(helper, "M10bWatcher", seen);
        Zombie zombie = zombie(helper);
        startTracking(watcher, zombie);
        helper.assertTrue(seen.stream().noneMatch(p -> p.entityId() == zombie.getId()), "No body, no packet");

        var cyberArm = MobLoadout.Implant.of(ResourceLocation.fromNamespaceAndPath("anatomica_example", "cyber_arm"));
        AnatomicaApi.mobBodies().assign(zombie, MobLoadout.builder().missing(BodyParts.LEFT_ARM)
                .implant(cyberArm).missing(BodyParts.LEFT_LEG).build());
        BodyAppearance armed = M9GameTests.last(seen, zombie);
        helper.assertTrue(armed.isPartMissing(CoreIds.LEFT_LEG) && !armed.legless()
                && armed.visibleParts().get(CoreIds.LEFT_ARM).state() == CorePartState.REPLACED, "Assigned: " + armed);

        seen.clear();
        startTracking(watcher, zombie);
        helper.assertTrue(M9GameTests.last(seen, zombie).equals(armed), "A later player gets the same");

        seen.clear();
        BodySyncEvents.onDatapackSync(new OnDatapackSyncEvent(helper.getLevel().getServer().getPlayerList(), null));
        helper.assertTrue(M9GameTests.last(seen, zombie).equals(armed), "A reload sends it again");

        AnatomicaApi.mobBodies().clear(zombie);
        BodyAppearance natural = BodyAppearance.naturalDefault(AnatomicaRuntime.body().serverDataPack().schema());
        helper.assertTrue(M9GameTests.last(seen, zombie).equals(natural), "Cleared: " + M9GameTests.last(seen, zombie));
        seen.clear();
        startTracking(watcher, zombie);
        helper.assertTrue(seen.stream().noneMatch(p -> p.entityId() == zombie.getId()), "No body any more");
        helper.getLevel().removePlayerImmediately(watcher, Entity.RemovalReason.DISCARDED);
        helper.succeed();
    }

    /** Others see whole limbs, but the hitbox stays honest: {@code legless} is sent, {@code lowered} is not (Spec 11.6). */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10b_watchersSeeTheConcealedMob(GameTestHelper helper) {
        AnatomicaDataPack base = AnatomicaRuntime.body().serverDataPack();
        EffectParser parser = new EffectParser(EffectTypeRegistry.builtIns(), new EffectParser.Options(id -> true,
                id -> true, false, EffectParser.Options.ACCEPT_ALL.conditionTypes(),
                RequirementBridge.factory(helper.getLevel().registryAccess())), Set.of(), AnatomicaMod.LOGGER::warn);
        Map<AnatomicaId, ImplantDefinition> implants = new LinkedHashMap<>(base.implants());
        implants.put(CLOAK, ImplantDefinition.builder(CLOAK, ImplantKind.EXTENSION)
                .slotCategories(Set.of(AnatomicaId.of("anatomica_example", "torso_mount")))
                .effectSet(parser.parseImplantEffects("test.json", CLOAK, JsonParser.parseString("""
                        {"cloak": {"type": "anatomica:conceal",
                          "parts": ["anatomica:left_arm", "anatomica:left_leg", "anatomica:right_leg"],
                          "requirements": {"predicates": {"condition": "minecraft:inverted", "term": {
                            "condition": "minecraft:entity_properties", "entity": "this",
                            "predicate": {"flags": {"is_sprinting": true}}}}}}}""").getAsJsonObject()))
                .build());
        List<SyncAppearancePayload> seen = new ArrayList<>();
        ServerPlayer watcher = M9GameTests.watcher(helper, "M10bCloak", seen);
        Zombie zombie = zombie(helper);
        startTracking(watcher, zombie);
        AnatomicaRuntime.body().setServerDataPack(base.with(DatapackSections.IMPLANTS, implants));
        try {
            AnatomicaApi.mobBodies().assign(zombie, MobLoadout.builder().missing(BodyParts.LEFT_ARM)
                    .missing(BodyParts.LEFT_LEG).missing(BodyParts.RIGHT_LEG)
                    .implant(MobLoadout.Implant.of(IdConvert.toMc(CLOAK))).build());
            RuntimeTicker.poll(zombie);
            BodyAppearance real = AnatomicaRuntime.body().resolveAppearance(zombie);
            helper.assertTrue(real.isPartMissing(CoreIds.LEFT_ARM) && real.lowered(), "The server knows: " + real);
            BodyAppearance cloaked = M9GameTests.last(seen, zombie);
            helper.assertTrue(!cloaked.isPartMissing(CoreIds.LEFT_ARM) && !cloaked.isPartMissing(CoreIds.LEFT_LEG)
                    && !cloaked.lowered() && cloaked.legless(), "Cloaked: " + cloaked);
            assertHeight(helper, zombie, ZOMBIE_HEIGHT * LEGLESS_FACTOR, "Cloaked");

            zombie.setSprinting(true);
            RuntimeTicker.poll(zombie);
            helper.assertTrue(M9GameTests.last(seen, zombie).equals(real), "Sprinting reveals it");
        } finally {
            AnatomicaRuntime.body().setServerDataPack(base);
            zombie.discard();
            helper.getLevel().removePlayerImmediately(watcher, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10b_leglessMobsAreShorter(GameTestHelper helper) {
        Zombie zombie = zombie(helper);
        assertHeight(helper, zombie, ZOMBIE_HEIGHT, "Whole");
        AnatomicaApi.mobBodies().assign(zombie, MobLoadout.builder().missing(BodyParts.LEFT_LEG).build());
        assertHeight(helper, zombie, ZOMBIE_HEIGHT, "One leg is enough");
        AnatomicaApi.mobBodies().assign(zombie, LEGLESS);
        assertHeight(helper, zombie, ZOMBIE_HEIGHT * LEGLESS_FACTOR, "Legless");

        zombie.setBaby(true);
        zombie.refreshDimensions();
        assertHeight(helper, zombie, EntityType.ZOMBIE.getDimensions().scale(0.5F).height() * LEGLESS_FACTOR, "Baby");
        zombie.setBaby(false);
        zombie.getAttribute(Attributes.SCALE).setBaseValue(2.0);
        zombie.refreshDimensions();
        assertHeight(helper, zombie, ZOMBIE_HEIGHT * 2.0F * LEGLESS_FACTOR, "Scaled");
        zombie.getAttribute(Attributes.SCALE).setBaseValue(1.0);

        AnatomicaApi.mobBodies().clear(zombie);
        assertHeight(helper, zombie, ZOMBIE_HEIGHT, "Cleared");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10b_aLoadedLeglessMobIsShortAtOnce(GameTestHelper helper) {
        Zombie zombie = zombie(helper);
        AnatomicaApi.mobBodies().assign(zombie, LEGLESS);
        assertHeight(helper, M10GameTests.reloaded(helper, zombie), ZOMBIE_HEIGHT * LEGLESS_FACTOR, "Loaded");
        helper.succeed();
    }

    /** With default attachments the seat is at the feet, so a lowered model sits on its mount instead of in it. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void m10b_aLeglessRiderSitsOnItsMount(GameTestHelper helper) {
        Mob mount = helper.spawnWithNoFreeWill(EntityType.SPIDER, 2, 1, 2);
        Zombie zombie = zombie(helper);
        AnatomicaApi.mobBodies().assign(zombie, LEGLESS);
        helper.assertTrue(zombie.startRiding(mount, true), "Riding");
        mount.positionRider(zombie);
        double seat = mount.getPassengerRidingPosition(zombie).y;
        helper.assertTrue(Math.abs(zombie.getY() - seat) < 1.0E-4, "At " + zombie.getY() + ", seat " + seat);
        helper.succeed();
    }
}
