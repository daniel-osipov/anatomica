package io.github.danielosipov.anatomica.example;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Opens {@link ExampleInspectScreen} when the local player uses the inspector on an entity. */
@EventBusSubscriber(modid = AnatomicaExampleMod.MOD_ID, value = Dist.CLIENT)
public final class ExampleInspectClient {
    private ExampleInspectClient() {}

    /** Runs before {@link ExampleInspector} cancels the event (cancelled events skip normal-priority listeners). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getLevel().isClientSide() && event.getEntity() == mc.player
                && event.getItemStack().is(ExampleInspector.INSPECTOR.get())
                && AnatomicaApi.body(event.getTarget()).isPresent()) { // players and corpses only
            mc.setScreen(new ExampleInspectScreen(event.getTarget()));
        }
    }
}
