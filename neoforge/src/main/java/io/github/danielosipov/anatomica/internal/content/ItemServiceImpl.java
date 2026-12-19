package io.github.danielosipov.anatomica.internal.content;

import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.item.ItemService;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;

/**
 * {@link ItemService} backed by the library's items and components.
 */
public final class ItemServiceImpl implements ItemService {
    public static final ItemServiceImpl INSTANCE = new ItemServiceImpl();

    private ItemServiceImpl() {}

    @Override
    public ItemStack createImplant(ResourceLocation implantId) {
        return createImplant(implantId, Optional.empty());
    }

    @Override
    public ItemStack createImplant(ResourceLocation implantId, String variant) {
        return createImplant(implantId, Optional.of(variant));
    }

    /** One generic implant item of {@code variant} (empty: the base). */
    public ItemStack createImplant(ResourceLocation implantId, Optional<String> variant) {
        Objects.requireNonNull(implantId, "implantId");
        ItemStack stack = new ItemStack(AnatomicaContent.IMPLANT_ITEM.get());
        stack.set(AnatomicaContent.IMPLANT.get(), implantId);
        variant.ifPresent(v -> stack.set(AnatomicaContent.VARIANT.get(), v));
        // Stacks are created on either side (procedures on the server, the creative tab on the client).
        AnatomicaId coreId = IdConvert.toCore(implantId);
        AnatomicaRuntime.body().serverDataPack().implant(coreId, variant)
                .or(() -> AnatomicaRuntime.body().dataPack(true).implant(coreId, variant))
                .flatMap(def -> def.customModelData().isPresent()
                        ? Optional.of(def.customModelData().getAsInt())
                        : Optional.empty())
                .ifPresent(cmd -> stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(cmd)));
        return stack;
    }

    @Override
    public ItemStack createBodyPart(ResourceLocation partId, PartOrigin origin) {
        Objects.requireNonNull(partId, "partId");
        Objects.requireNonNull(origin, "origin");
        ItemStack stack = new ItemStack(AnatomicaContent.BODY_PART_ITEM.get());
        stack.set(AnatomicaContent.BODY_PART.get(), partId);
        stack.set(AnatomicaContent.ORIGIN.get(), origin);
        return stack;
    }

    @Override
    public DataComponentType<ResourceLocation> implantComponent() {
        return AnatomicaContent.IMPLANT.get();
    }

    @Override
    public DataComponentType<String> variantComponent() {
        return AnatomicaContent.VARIANT.get();
    }

    @Override
    public Optional<ResourceLocation> implantId(ItemStack stack) {
        Objects.requireNonNull(stack, "stack");
        ResourceLocation own = stack.get(AnatomicaContent.IMPLANT.get());
        if (own != null) {
            return Optional.of(own);
        }
        return stack.isEmpty() || stack.has(AnatomicaContent.BODY_PART.get())
                ? Optional.empty() : ItemBindings.implantFor(stack.getItem());
    }

    @Override
    public Optional<String> implantVariant(ItemStack stack) {
        Objects.requireNonNull(stack, "stack");
        return Optional.ofNullable(stack.get(AnatomicaContent.VARIANT.get()));
    }

    @Override
    public Optional<ResourceLocation> bodyPartId(ItemStack stack) {
        Objects.requireNonNull(stack, "stack");
        return Optional.ofNullable(stack.get(AnatomicaContent.BODY_PART.get()));
    }

    @Override
    public Optional<PartOrigin> origin(ItemStack stack) {
        Objects.requireNonNull(stack, "stack");
        return Optional.ofNullable(stack.get(AnatomicaContent.ORIGIN.get()));
    }

    @Override
    public void setOrigin(ItemStack stack, PartOrigin origin) {
        Objects.requireNonNull(stack, "stack");
        Objects.requireNonNull(origin, "origin");
        stack.set(AnatomicaContent.ORIGIN.get(), origin);
    }
}
