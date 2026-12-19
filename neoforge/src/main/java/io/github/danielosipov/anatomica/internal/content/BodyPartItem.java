package io.github.danielosipov.anatomica.internal.content;

import io.github.danielosipov.anatomica.api.body.PartOrigin;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * The generic natural body part item ({@code anatomica:body_part}); its components carry part and origin (Spec 12).
 * Decay arrives in M2b.
 */
public final class BodyPartItem extends Item {
    public BodyPartItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        ResourceLocation part = stack.get(AnatomicaContent.BODY_PART.get());
        if (part == null) {
            return super.getName(stack);
        }
        return Component.translatableWithFallback(part.toLanguageKey("body_part"), part.toString());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        appendOrigin(stack, tooltip);
    }

    static void appendOrigin(ItemStack stack, List<Component> tooltip) {
        PartOrigin origin = stack.get(AnatomicaContent.ORIGIN.get());
        if (origin == null) {
            return;
        }
        Component line = switch (origin) {
            case PartOrigin.Self ignored -> null;
            case PartOrigin.PlayerOrigin player -> Component.translatableWithFallback("tooltip.anatomica.origin.player",
                    "From %s", player.playerName().orElse(player.playerId().toString()));
            case PartOrigin.MobOrigin mob -> Component.translatableWithFallback("tooltip.anatomica.origin.mob",
                    "From %s", Component.translatable(mob.entityTypeId().toLanguageKey("entity")));
        };
        if (line != null) {
            tooltip.add(line.copy().withStyle(ChatFormatting.GRAY));
        }
    }
}
