package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.AnatomicaGameTests.createConnectedMockServerPlayer;
import static io.github.danielosipov.anatomica.internal.gametest.AnatomicaGameTests.setPart;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.Deficits;
import io.github.danielosipov.anatomica.api.body.Functions;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSource;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.api.runtime.ActivationResult;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import io.github.danielosipov.anatomica.internal.deficit.DeficitAccess;
import io.github.danielosipov.anatomica.internal.network.AnatomicaNetwork.SyncAppearancePayload;
import io.github.danielosipov.anatomica.internal.runtime.RuntimeTicker;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** M9a: removable skin and concealment, checked on the packets another player really receives (Spike 18). */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class M9GameTests {
    private static final float HIT = 4.0F;
    static final ProcedureItemSource BENCH = new ProcedureItemSource() {
        @Override
        public boolean has(ItemStack expected) {
            return true;
        }

        @Override
        public void take(ItemStack expected) {
        }
    };

    private M9GameTests() {}

    private static ResourceLocation ex(String path) {
        return ResourceLocation.fromNamespaceAndPath("anatomica_example", path);
    }

    private static ServerPlayer patient(GameTestHelper helper, String name) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, name);
        sp.setGameMode(GameType.SURVIVAL);
        sp.spawnInvulnerableTime = 0;
        sp.moveTo(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
        return sp;
    }

    private static List<ItemStack> operate(GameTestHelper helper, Entity patient, ProcedureStep... steps) {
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

    /** A player in the level whose client "has" the mod; {@code seen} collects the appearances sent to them. */
    static ServerPlayer watcher(GameTestHelper helper, String name, List<SyncAppearancePayload> seen) {
        ServerPlayer sp = createConnectedMockServerPlayer(helper, name);
        sp.connection = new ServerGamePacketListenerImpl(sp.server, sp.connection.getConnection(), sp,
                CommonListenerCookie.createInitial(sp.getGameProfile(), false)) {
            @Override
            public boolean hasChannel(ResourceLocation payloadId) {
                return true;
            }

            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof SyncAppearancePayload payload) {
                    seen.add(payload);
                }
            }
        };
        sp.moveTo(helper.absoluteVec(new Vec3(1.5, 1.0, 1.5)));
        helper.getLevel().addNewPlayer(sp);
        sp.connection.chunkSender.sendNextChunks(sp);
        return sp;
    }

    static BodyAppearance last(List<SyncAppearancePayload> seen, Entity target) {
        return seen.stream().filter(p -> p.entityId() == target.getId()).reduce((a, b) -> b).orElseThrow().appearance();
    }

    private static void assertHit(GameTestHelper helper, ServerPlayer sp, DamageSource source, float expected,
            String message) {
        sp.invulnerableTime = 0;
        sp.setHealth(sp.getMaxHealth());
        sp.hurt(source, HIT);
        float lost = sp.getMaxHealth() - sp.getHealth();
        helper.assertTrue(lost == expected, message + ": lost " + lost);
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m9_skinComesOffAndGoesBackOn(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M9Skin");
        ItemStack skin = operate(helper, sp, ProcedureStep.remove(BodyParts.SKIN)).getFirst();
        var body = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(body.isSkinless() && !body.hasFunction(Functions.INTEGUMENT), "No skin");
        helper.assertTrue(body.activeDeficits().contains(Deficits.NO_SKIN), "Deficits: " + body.activeDeficits());
        RuntimeTicker.poll(sp);
        helper.assertTrue(sp.getData(BodyAttachments.BODY).graceTimers().isEmpty(), "Not lethal");

        operate(helper, sp, ProcedureStep.install(skin, BodyParts.SKIN));
        body = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(!body.isSkinless() && body.isUnmodified(), "The same skin again");

        operate(helper, sp, ProcedureStep.remove(BodyParts.SKIN),
                ProcedureStep.install(AnatomicaApi.items().createImplant(ex("synthskin")), BodyParts.SKIN));
        body = AnatomicaApi.body(sp).orElseThrow();
        helper.assertTrue(!body.isSkinless() && body.activeDeficits().isEmpty(), "Synthskin does the job");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m9_skinlessTakesDoubleDamageExceptPastArmor(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M9Damage");
        DamageSource cactus = sp.damageSources().cactus();
        DamageSource magic = sp.damageSources().magic();
        assertHit(helper, sp, cactus, HIT, "With skin");
        setPart(sp, CoreIds.SKIN, CorePartState.MISSING);
        assertHit(helper, sp, cactus, HIT * 2.0F, "Without skin");
        assertHit(helper, sp, magic, HIT, "#bypasses_armor is excepted");

        sp.invulnerableTime = 0;
        sp.hurt(cactus, Float.MAX_VALUE);
        helper.assertTrue(sp.isDeadOrDying(), "An overflowing hit still kills, health " + sp.getHealth());

        sp.setGameMode(GameType.CREATIVE);
        helper.assertTrue(DeficitAccess.enforced(sp).damageTaken().isEmpty(), "Suspended in Creative");
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m9_othersReceiveTheConcealedBody(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M9Holo");
        List<SyncAppearancePayload> seen = new ArrayList<>();
        ServerPlayer watcher = watcher(helper, "M9Watcher", seen);
        operate(helper, sp, ProcedureStep.remove(BodyParts.LEFT_ARM), ProcedureStep.remove(BodyParts.SKIN),
                ProcedureStep.replace(AnatomicaApi.items().createImplant(ex("cyber_arm")), BodyParts.RIGHT_ARM),
                ProcedureStep.addExtension(AnatomicaApi.items().createImplant(ex("holo_sleeve")),
                        new SlotAddress.PartSlot(BodyParts.TORSO, "bay_a")));
        AnatomicaRuntime.body().onStartTracking(watcher, sp);
        BodyAppearance real = last(seen, sp);
        helper.assertTrue(real.isPartMissing(CoreIds.LEFT_ARM) && real.skinless()
                && real.visibleParts().get(CoreIds.RIGHT_ARM).state() == CorePartState.REPLACED, "Sleeve off: " + real);

        UUID sleeve = AnatomicaApi.body(sp).orElseThrow().implants().stream()
                .filter(i -> i.implantId().equals(ex("holo_sleeve"))).findFirst().orElseThrow().instanceId();
        int before = seen.size();
        helper.assertTrue(AnatomicaApi.runtime().activateAbility(sp, sleeve, ex("hologram")) == ActivationResult.SUCCESS,
                "Switch on");
        helper.assertTrue(seen.size() == before + 1, "The toggle reaches the watcher at once");
        BodyAppearance natural = BodyAppearance.naturalDefault(AnatomicaRuntime.body().serverDataPack().schema());
        helper.assertTrue(last(seen, sp).equals(natural), "Nothing to reveal in the packet: " + last(seen, sp));
        helper.assertTrue(AnatomicaRuntime.body().resolveAppearance(sp).equals(real), "The server keeps the real body");
        RuntimeTicker.poll(sp);
        helper.assertTrue(seen.size() == before + 1, "An unchanged appearance is not sent again");

        sp.setSprinting(true);
        RuntimeTicker.poll(sp);
        helper.assertTrue(last(seen, sp).equals(real), "A failed requirement reveals the body");
        sp.setSprinting(false);
        RuntimeTicker.poll(sp);
        helper.assertTrue(last(seen, sp).equals(natural), "And conceals it again");

        CorpseEntity corpse = CorpseEntity.create(helper.getLevel(), sp, sp.getData(BodyAttachments.BODY), List.of());
        AnatomicaRuntime.body().onStartTracking(watcher, corpse);
        helper.assertTrue(last(seen, corpse).equals(natural), "A corpse keeps its hologram");
        helper.getLevel().removePlayerImmediately(watcher, Entity.RemovalReason.DISCARDED);
        helper.succeed();
    }

    @GameTest(templateNamespace = "anatomica", template = "empty", timeoutTicks = 40)
    public static void m9_aSkinlessCorpseLooksSkinless(GameTestHelper helper) {
        ServerPlayer sp = patient(helper, "M9Corpse");
        List<SyncAppearancePayload> seen = new ArrayList<>();
        ServerPlayer watcher = watcher(helper, "M9Mourner", seen);
        setPart(sp, CoreIds.SKIN, CorePartState.MISSING);
        CorpseEntity corpse = CorpseEntity.create(helper.getLevel(), sp, sp.getData(BodyAttachments.BODY), List.of());
        AnatomicaRuntime.body().onStartTracking(watcher, corpse);
        helper.assertTrue(last(seen, corpse).skinless(), "Spec 11.7");
        helper.assertTrue(AnatomicaApi.body(corpse).orElseThrow().isSkinless(), "And in the API");
        helper.getLevel().removePlayerImmediately(watcher, Entity.RemovalReason.DISCARDED);
        helper.succeed();
    }
}
