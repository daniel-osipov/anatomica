package io.github.danielosipov.anatomica.internal.content;

import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * The generic {@code anatomica:implant} item; its {@code anatomica:implant} component names the definition (Spec 14.2).
 */
public final class ImplantItem extends Item {
    public ImplantItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        ResourceLocation id = stack.get(AnatomicaContent.IMPLANT.get());
        if (id == null) {
            return super.getName(stack);
        }
        return DisplayNames.implant(id, Optional.ofNullable(stack.get(AnatomicaContent.VARIANT.get())));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        ResourceLocation id = stack.get(AnatomicaContent.IMPLANT.get());
        if (id == null) {
            return;
        }
        // Tooltips run on the client, so read the client registry projection (Spike 8).
        Optional<ImplantDefinition> def = AnatomicaRuntime.body().dataPack(true).implant(IdConvert.toCore(id),
                Optional.ofNullable(stack.get(AnatomicaContent.VARIANT.get())));
        if (def.isEmpty()) {
            tooltip.add(Component.translatableWithFallback("tooltip.anatomica.implant.unknown", "Unknown implant: %s", id.toString())
                    .withStyle(ChatFormatting.RED));
            return;
        }
        String kind = def.get().kind().wireName();
        tooltip.add(Component.translatableWithFallback("tooltip.anatomica.implant.kind." + kind, kind)
                .withStyle(ChatFormatting.GRAY));
        if (!def.get().tags().isEmpty()) {
            tooltip.add(Component.literal(def.get().tags().stream().map(Object::toString).sorted()
                    .reduce((a, b) -> a + ", " + b).orElse("")).withStyle(ChatFormatting.DARK_GRAY));
        }
        BodyPartItem.appendOrigin(stack, tooltip);
    }
}
