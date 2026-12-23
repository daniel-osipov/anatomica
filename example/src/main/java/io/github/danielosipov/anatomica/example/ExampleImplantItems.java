package io.github.danielosipov.anatomica.example;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Implants with their own item type (Spec 14.2): the item carries the implant component, so procedures accept it, and
 * removal returns this item (with its name and data, and the ward's cooldown on it) instead of the generic one.
 */
public final class ExampleImplantItems {
    public static final ResourceLocation GUARDIAN_CHIP_ID =
            ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID, "guardian_chip");

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AnatomicaExampleMod.MOD_ID);
    // The properties are built during item registration, after the library registered its components.
    public static final DeferredItem<Item> GUARDIAN_CHIP = ITEMS.registerItem("guardian_chip", properties ->
            new Item(properties.stacksTo(1).component(AnatomicaApi.items().implantComponent(), GUARDIAN_CHIP_ID)));

    static {
        // Nothing but their model is special about these.
        for (String name : List.of("cyber_arm", "night_lens")) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(AnatomicaExampleMod.MOD_ID, name);
            ITEMS.registerItem(name, properties ->
                    new Item(properties.stacksTo(1).component(AnatomicaApi.items().implantComponent(), id)));
        }
    }

    private ExampleImplantItems() {}
}
