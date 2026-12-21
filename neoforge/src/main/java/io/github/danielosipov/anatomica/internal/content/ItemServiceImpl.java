package io.github.danielosipov.anatomica.internal.content;

import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.PartOrigin;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.body.SlotInfo;
import io.github.danielosipov.anatomica.api.item.ItemService;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.neoforged.fml.util.thread.EffectiveSide;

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

    /** One item of {@code variant} (empty: the base): the definition's own, or the generic one. */
    public ItemStack createImplant(ResourceLocation implantId, Optional<String> variant) {
        Objects.requireNonNull(implantId, "implantId");
        // Stacks are created on either side (procedures on the server, the creative tab on the client).
        AnatomicaId coreId = IdConvert.toCore(implantId);
        Optional<ImplantDefinition> definition = AnatomicaRuntime.body().serverDataPack().implant(coreId, variant)
                .or(() -> AnatomicaRuntime.body().dataPack(true).implant(coreId, variant));
        ItemStack stack = new ItemStack(definition.flatMap(ImplantDefinition::item).flatMap(ItemBindings::item)
                .orElseGet(AnatomicaContent.IMPLANT_ITEM));
        if (!implantId(stack).equals(Optional.of(implantId))) {
            stack.set(AnatomicaContent.IMPLANT.get(), implantId);
        }
        variant.ifPresent(v -> stack.set(AnatomicaContent.VARIANT.get(), v));
        definition.flatMap(def -> def.customModelData().isPresent()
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
    public List<SlotAddress> places(BodyView body, ItemStack stack) {
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(stack, "stack");
        if (body.isAppearanceOnly()) {
            return List.of();
        }
        Optional<ResourceLocation> ownPart = bodyPartId(stack);
        if (ownPart.isPresent()) {
            return ownPart.filter(body.parts()::containsKey).<List<SlotAddress>>map(part ->
                    List.of(new SlotAddress.PartTarget(part))).orElse(List.of());
        }
        Optional<ImplantDefinition> implant = implantId(stack).flatMap(id ->
                AnatomicaRuntime.body().dataPack(EffectiveSide.get().isClient()).implant(IdConvert.toCore(id)));
        if (implant.isEmpty()) {
            return List.of();
        }
        ImplantDefinition def = implant.get();
        if (def.kind() == ImplantKind.REPLACEMENT) {
            return body.parts().keySet().stream().filter(part -> def.targets().contains(IdConvert.toCore(part)))
                    .<SlotAddress>map(SlotAddress.PartTarget::new).toList();
        }
        return body.slots().values().stream().filter(slot -> def.fits(slot.category().map(IdConvert::toCore)))
                .map(SlotInfo::address).toList();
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
