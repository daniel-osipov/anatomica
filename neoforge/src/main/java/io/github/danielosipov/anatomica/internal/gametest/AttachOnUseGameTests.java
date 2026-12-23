package io.github.danielosipov.anatomica.internal.gametest;

import static io.github.danielosipov.anatomica.internal.gametest.TestTool.patient;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.decay.FreshnessApi;
import io.github.danielosipov.anatomica.api.procedure.ProcedureCause;
import io.github.danielosipov.anatomica.api.procedure.ProcedureEvent;
import io.github.danielosipov.anatomica.api.procedure.ProcedureItemSink;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.content.AnatomicaContent;
import io.github.danielosipov.anatomica.internal.content.AttachOnUse;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Body parts that attach on use, which a world switches on with an item tag (Spec 14.2.2). */
@GameTestHolder(AnatomicaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AttachOnUseGameTests {
    private AttachOnUseGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void attachonuse_bodyPartsNeedTheTag(GameTestHelper helper) {
        ServerPlayer sp = without(helper, "AttachTag", BodyParts.LEFT_ARM);
        sp.setItemInHand(InteractionHand.MAIN_HAND, part(BodyParts.LEFT_ARM));
        use(sp);
        helper.assertTrue(isMissing(sp, BodyParts.LEFT_ARM) && !sp.getMainHandItem().isEmpty(), "Off by default");
        withTag(() -> {
            use(sp);
            helper.assertTrue(!isMissing(sp, BodyParts.LEFT_ARM) && sp.getMainHandItem().isEmpty(), "The tag turns it on");
            sp.setItemInHand(InteractionHand.MAIN_HAND, part(BodyParts.LEFT_ARM));
            use(sp);
            helper.assertTrue(!sp.getMainHandItem().isEmpty(), "An arm that is there is never replaced");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void attachonuse_refusesWhatIsSpoiledFatalOrOutOfReach(GameTestHelper helper) {
        ServerPlayer sp = without(helper, "AttachRefused", BodyParts.LEFT_ARM);
        withTag(() -> {
            ItemStack spoiled = part(BodyParts.LEFT_ARM);
            FreshnessApi.attach(spoiled, 10L, false, sp.level().getGameTime() - 100L);
            sp.setItemInHand(InteractionHand.MAIN_HAND, spoiled);
            use(sp);
            helper.assertTrue(isMissing(sp, BodyParts.LEFT_ARM) && !sp.getMainHandItem().isEmpty(), "A spoiled arm stays off");

            sp.setItemInHand(InteractionHand.MAIN_HAND, part(BodyParts.LEFT_ARM));
            withWarning(sp, "fatal", () -> use(sp));
            helper.assertTrue(isMissing(sp, BodyParts.LEFT_ARM) && !sp.getMainHandItem().isEmpty(), "Fatal is refused");
            withWarning(sp, "test:risky", () -> use(sp));
            helper.assertTrue(!isMissing(sp, BodyParts.LEFT_ARM), "Any other warning counts as acknowledged");

            remove(sp, BodyParts.LEFT_ARM, BodyParts.RIGHT_ARM);
            sp.setItemInHand(InteractionHand.MAIN_HAND, part(BodyParts.LEFT_ARM));
            use(sp);
            helper.assertTrue(isMissing(sp, BodyParts.LEFT_ARM), "Without hands nobody can attach anything");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void attachonuse_machinesDoNotOperateOnThemselves(GameTestHelper helper) {
        ServerPlayer machine = FakePlayerFactory.getMinecraft(helper.getLevel());
        machine.setData(BodyAttachments.BODY, BodyState.empty().withPartState(
                AnatomicaRuntime.body().serverDataPack().schema(), CoreIds.LEFT_ARM, CorePartState.MISSING));
        boolean kept;
        try {
            machine.setItemInHand(InteractionHand.MAIN_HAND, part(BodyParts.LEFT_ARM));
            withTag(() -> use(machine));
            kept = isMissing(machine, BodyParts.LEFT_ARM) && !machine.getMainHandItem().isEmpty();
        } finally {
            machine.getInventory().clearContent();
            machine.removeData(BodyAttachments.BODY);
        }
        helper.assertTrue(kept, "The item of a machine's fake player stays an item");
        helper.succeed();
    }

    private static ServerPlayer without(GameTestHelper helper, String name, ResourceLocation... parts) {
        ServerPlayer sp = patient(helper, name);
        remove(sp, parts);
        return sp;
    }

    private static void remove(ServerPlayer sp, ResourceLocation... parts) {
        AnatomicaApi.procedures().applyInstant(sp, Arrays.stream(parts).<ProcedureStep>map(ProcedureStep::remove).toList(),
                ProcedureItemSink.CONSUME, ProcedureCause.INJURY).acknowledgeAll().apply();
    }

    private static ItemStack part(ResourceLocation id) {
        return AnatomicaApi.items().createBodyPart(id, PartOrigin.SELF);
    }

    private static boolean isMissing(ServerPlayer sp, ResourceLocation part) {
        return AnatomicaApi.body(sp).orElseThrow().part(part).orElseThrow().isMissing();
    }

    private static void use(ServerPlayer sp) {
        sp.gameMode.useItem(sp, sp.level(), sp.getMainHandItem(), InteractionHand.MAIN_HAND);
    }

    private static void withWarning(ServerPlayer sp, String code, Runnable test) {
        Consumer<ProcedureEvent.Validate> warn = event -> {
            if (event.procedure().patient() == sp) {
                event.addWarning(code, Component.literal(code));
            }
        };
        NeoForge.EVENT_BUS.addListener(ProcedureEvent.Validate.class, warn);
        try {
            test.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(warn);
        }
    }

    /** Runs {@code test} as if a datapack had put {@code anatomica:body_part} into the tag. */
    private static void withTag(Runnable test) {
        Map<TagKey<Item>, List<Holder<Item>>> before = new HashMap<>();
        BuiltInRegistries.ITEM.getTags().forEach(tag -> before.put(tag.getFirst(), tag.getSecond().stream().toList()));
        Map<TagKey<Item>, List<Holder<Item>>> with = new HashMap<>(before);
        List<Holder<Item>> items = new ArrayList<>(before.getOrDefault(AttachOnUse.BODY_PARTS, List.of()));
        items.add(BuiltInRegistries.ITEM.wrapAsHolder(AnatomicaContent.BODY_PART_ITEM.get()));
        with.put(AttachOnUse.BODY_PARTS, items);
        BuiltInRegistries.ITEM.bindTags(with);
        try {
            test.run();
        } finally {
            BuiltInRegistries.ITEM.bindTags(before);
        }
    }
}
