package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.AnatomicaGameTests.createConnectedMockServerPlayer;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.decay.FreshnessApi;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.RunningProcedure;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.procedure.ItemPayload;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.content.BodyItems;
import io.github.danielosipov.anatomica.internal.corpse.CorpseEntity;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.procedure.ProcedureServiceImpl;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Items entering and leaving a body (Spec 15.1, 16.2). */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BodyItemsGameTests {
    private static final int SURGERY_TICKS = 20;

    private BodyItemsGameTests() {}

    @GameTest(template = "empty")
    public static void bodyItems_theOwnersPartsBecomeSelfAndNameTheOwnerAgain(GameTestHelper helper) {
        ServerPlayer owner = createConnectedMockServerPlayer(helper, "ItemsOwner");
        ServerPlayer other = createConnectedMockServerPlayer(helper, "ItemsOther");
        PartOrigin ownOrigin = new PartOrigin.PlayerOrigin(owner.getUUID(), Optional.of("ItemsOwner"));
        ItemStack heart = AnatomicaApi.items().createBodyPart(BodyParts.HEART, ownOrigin);

        helper.assertTrue(origin(BodyItems.of(owner), heart).equals(OriginRecord.SELF), "The owner's own heart is SELF");
        helper.assertTrue(origin(BodyItems.of(other), heart) instanceof OriginRecord.Player p
                && p.uuid().equals(owner.getUUID()), "In another body it stays the owner's");
        helper.assertTrue(BodyItems.of(owner).toPayload(new ItemStack(Items.STICK)).isEmpty(), "A stick is no payload");

        ItemStack back = BodyItems.of(owner).toStack(BodyItems.of(owner).toPayload(heart).orElseThrow());
        helper.assertTrue(AnatomicaApi.items().origin(back).equals(Optional.of(ownOrigin)),
                "It leaves with the owner's name, was " + AnatomicaApi.items().origin(back));
        helper.assertTrue(FreshnessApi.get(back).isPresent(), "It decays from here on");
        helper.succeed();
    }

    private static OriginRecord origin(BodyItems items, ItemStack part) {
        return ((ItemPayload.NaturalPart) items.toPayload(part).orElseThrow()).origin();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void bodyItems_partsAgeWithTheCorpseDuringALongSurgery(GameTestHelper helper) {
        ServerPlayer owner = createConnectedMockServerPlayer(helper, "ItemsCorpse");
        CorpseEntity corpse = CorpseEntity.create(helper.getLevel(), owner, BodyState.empty(), List.of());
        List<ItemStack> taken = new ArrayList<>();
        Procedure removal = Procedure.builder(corpse).source(ProcedureServiceImpl.CREATIVE_SOURCE).sink(taken::add)
                .steps(List.of(ProcedureStep.remove(BodyParts.HEART))).build();
        RunningProcedure surgery = AnatomicaApi.procedures().start(removal,
                AnatomicaApi.procedures().validate(removal).warnings());

        helper.runAfterDelay(SURGERY_TICKS, () -> {
            helper.assertTrue(surgery.complete().isValid(), "The surgery succeeds");
            long total = AnatomicaRuntime.body().serverDataPack()
                    .decayTicksFor(new ItemPayload.NaturalPart(IdConvert.toCore(BodyParts.HEART), OriginRecord.SELF))
                    .orElseThrow();
            long left = FreshnessApi.remaining(taken.getFirst(), helper.getLevel().getGameTime()).orElseThrow();
            helper.assertTrue(left <= total - SURGERY_TICKS, "The heart aged during the surgery: " + left + "/" + total);
            helper.succeed();
        });
    }
}
