package io.github.danielosipov.anatomica.internal.content;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureRejectedException;
import io.github.danielosipov.anatomica.api.procedure.ProcedureService;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ValidationResult;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.procedure.ProcedureEngine;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Using an item attaches it to its user, without tools or a surgeon (Spec 14.2.2). Off by default: body parts need the
 * item tag {@link #BODY_PARTS}, implants {@code attach_on_use} in their definition.
 */
public final class AttachOnUse {
    /** Body part items with this tag attach on use. Empty unless a datapack or mod adds {@code anatomica:body_part}. */
    public static final TagKey<Item> BODY_PARTS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "attach_on_use"));

    private AttachOnUse() {}

    /** Both sides decide alike whether the item is attached, so that the client does not predict its normal use. */
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        // A machine that uses items would lose them in the body of its fake player.
        if (player.isFakePlayer() || !isEnabled(stack, player.level().isClientSide())) {
            return;
        }
        Optional<BodyView> body = AnatomicaApi.body(player);
        if (body.isEmpty()) {
            return;
        }
        List<SlotAddress> free = AnatomicaApi.items().places(body.get(), stack).stream().filter(body.get()::isFree).toList();
        if (free.isEmpty()) {
            // The normal use goes on: an implant can be food.
            tell(player, Component.translatable("anatomica.attach.no_free_place", stack.getHoverName()));
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        if (player instanceof ServerPlayer patient) {
            attach(patient, stack.copyWithCount(1), player.isSecondaryUseActive() ? free.getLast() : free.getFirst());
        }
    }

    private static boolean isEnabled(ItemStack stack, boolean client) {
        ItemServiceImpl items = ItemServiceImpl.INSTANCE;
        if (items.bodyPartId(stack).isPresent()) {
            return stack.is(BODY_PARTS);
        }
        return items.implantId(stack).flatMap(id -> AnatomicaRuntime.body().dataPack(client)
                .implant(IdConvert.toCore(id), items.implantVariant(stack))).filter(ImplantDefinition::attachOnUse).isPresent();
    }

    /** Using the item is the patient's consent, so only a fatal warning stops it. */
    private static void attach(ServerPlayer patient, ItemStack one, SlotAddress place) {
        ProcedureService procedures = AnatomicaApi.procedures();
        Procedure op = Procedure.builder(patient).surgeon(patient)
                .source(procedures.inventorySource(patient)).sink(procedures.inventorySink(patient))
                .step(ProcedureStep.attach(one, place)).build();
        ValidationResult result = procedures.validate(op);
        if (result.warnings().stream().anyMatch(warning -> warning.code().equals(ProcedureEngine.FATAL))) {
            tell(patient, Component.translatable("anatomica.attach.fatal", one.getHoverName()));
            return;
        }
        if (result.isValid()) {
            try {
                result = procedures.start(op, result.warnings()).complete();
            } catch (ProcedureRejectedException rejected) {
                tell(patient, Component.translatable("anatomica.attach.rejected", one.getHoverName()));
                return;
            }
        }
        if (!result.isValid()) {
            tell(patient, result.errors().getFirst().text());
            return;
        }
        patient.level().playSound(null, patient.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(),
                SoundSource.PLAYERS, 1.0F, 1.0F);
    }

    /** Above the hotbar, from the server only: both sides see the same event. */
    private static void tell(Player player, Component message) {
        if (!player.level().isClientSide()) {
            player.displayClientMessage(message, true);
        }
    }
}
