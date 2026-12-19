package io.github.danielosipov.anatomica.example;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.inspection.BodyInspection;
import io.github.danielosipov.anatomica.api.procedure.Procedure;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Example inspection (Spec 13): using the inspector on a player or corpse opens a server-side inspection, so the
 * client's {@code BodyWidget} gets the full body. The example decides who may look (here: anyone holding the item)
 * and validates a sample procedure so the widget has messages to show. The client half is {@link ExampleInspectClient}.
 */
@EventBusSubscriber(modid = AnatomicaExampleMod.MOD_ID)
public final class ExampleInspector {
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AnatomicaExampleMod.MOD_ID);
    public static final DeferredItem<Item> INSPECTOR = ITEMS.registerSimpleItem("inspector", new Item.Properties().stacksTo(1));

    private ExampleInspector() {}

    @SubscribeEvent
    static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!event.getItemStack().is(INSPECTOR.get())) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer viewer)) {
            return;
        }
        BodyInspection inspection;
        try {
            inspection = AnatomicaApi.inspection().open(viewer, event.getTarget());
        } catch (IllegalArgumentException noBody) {
            viewer.displayClientMessage(Component.translatable("anatomica_example.inspector.no_body"), true);
            return;
        }
        // A sample plan the screen can show: removing the right arm, performed by the viewer.
        Procedure plan = Procedure.builder(event.getTarget()).surgeon(viewer)
                .source(AnatomicaApi.procedures().inventorySource(viewer))
                .sink(AnatomicaApi.procedures().inventorySink(viewer))
                .step(ProcedureStep.remove(BodyParts.RIGHT_ARM)).build();
        inspection.showValidation(AnatomicaApi.procedures().validate(plan));
    }
}
