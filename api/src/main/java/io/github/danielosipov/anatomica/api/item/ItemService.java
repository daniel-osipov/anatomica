package io.github.danielosipov.anatomica.api.item;

import io.github.danielosipov.anatomica.api.body.PartOrigin;
import java.util.Optional;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Creates and inspects library items. Obtain it from {@code AnatomicaApi.items()}.
 */
public interface ItemService {
    /**
     * Creates a generic implant item for an implant definition.
     *
     * @param implantId the implant definition ID (need not be loaded)
     * @return a new stack of one implant item
     */
    ItemStack createImplant(ResourceLocation implantId);

    /**
     * Creates a generic implant item of one variant of an implant definition (Spec 5.1).
     *
     * @param implantId the implant definition ID (need not be loaded)
     * @param variant the variant ID; one the definition does not have falls back to the base definition
     * @return a new stack of one implant item
     */
    ItemStack createImplant(ResourceLocation implantId, String variant);

    /**
     * Creates a natural body part item.
     *
     * @param partId the body part
     * @param origin where the part came from
     * @return a new stack of one body part item
     */
    ItemStack createBodyPart(ResourceLocation partId, PartOrigin origin);

    /**
     * Returns the {@code anatomica:implant} data component, which names an implant definition. Any item that carries
     * it is an implant, so a mod can give an implant its own item type, for example with
     * {@code new Item.Properties().component(AnatomicaApi.items().implantComponent(), implantId)}.
     *
     * <p>An installed implant keeps the whole item it was installed from. Removal returns that item, with its type,
     * name and other data, and with the implant's running cooldowns, maturation progress and hotkeys stored
     * on it, so reinstalling it restores them. If the item type no longer exists, or the item no longer carries the
     * installed implant, removal returns the generic implant item instead.
     *
     * @return the implant component type
     */
    DataComponentType<ResourceLocation> implantComponent();

    /**
     * Returns the {@code anatomica:variant} data component, which names the variant of an implant item (Spec 5.1).
     * Items without it are the base definition.
     *
     * @return the variant component type
     */
    DataComponentType<String> variantComponent();

    /**
     * Reads the implant a stack counts as: the one its {@linkplain #implantComponent() implant component} names, or
     * else the definition whose {@code items} list the item, directly or through an item tag (Spec 14.2.1).
     *
     * @param stack any item stack
     * @return the implant ID, or empty if the stack is not an implant
     */
    Optional<ResourceLocation> implantId(ItemStack stack);

    /**
     * Reads the variant of an implant item.
     *
     * @param stack any item stack
     * @return the variant ID, or empty for the base variant
     */
    Optional<String> implantVariant(ItemStack stack);

    /**
     * Reads the body part of a natural body part item.
     *
     * @param stack any item stack
     * @return the part ID, or empty if the stack is not a body part item
     */
    Optional<ResourceLocation> bodyPartId(ItemStack stack);

    /**
     * Reads the public origin component, which any item may carry (for example a tissue sample).
     *
     * @param stack any item stack
     * @return the origin, if present
     */
    Optional<PartOrigin> origin(ItemStack stack);

    /**
     * Sets the public origin component on a stack.
     *
     * @param stack the stack to modify
     * @param origin the origin to set
     */
    void setOrigin(ItemStack stack, PartOrigin origin);
}
