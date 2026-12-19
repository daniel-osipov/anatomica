package io.github.danielosipov.anatomica.internal.client.hud;

import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.hud.HudRows;
import io.github.danielosipov.anatomica.internal.client.ability.ClientAbilities;
import io.github.danielosipov.anatomica.internal.client.ability.ClientKeys;
import io.github.danielosipov.anatomica.internal.client.ability.RadialMenu;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.content.DisplayNames;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Abilities and zooms with a hotkey or a row in an implant's {@code hud} block: key, cooldown and state. */
final class AbilitiesElement extends RowElement {
    private static final int COLOR_COOLDOWN = 0xFFA0A0A0;

    @Override
    List<Row> rows(BodyView body) {
        LocalPlayer player = Minecraft.getInstance().player;
        BodyState state = player.getData(BodyAttachments.BODY);
        List<Row> rows = new ArrayList<>();
        long now = player.level().getGameTime();
        for (HudRows.AbilityRow row : HudRows.abilities(ClientAbilities.pack(), state,
                AnatomicaRuntime.body().evaluate(player))) {
            ImplantInstanceRecord inst = state.implants().get(row.instanceId());
            rows.add(row(new ClientAbilities.Entry(inst, ClientAbilities.pack().implant(inst).orElseThrow(),
                    row.abilityId()), now));
        }
        return rows;
    }

    private static Row row(ClientAbilities.Entry entry, long now) {
        MutableComponent text = Component.empty();
        entry.hotkey().ifPresent(key -> text.append("[").append(ClientKeys.name(key)).append("] "));
        text.append(DisplayNames.ability(IdConvert.toMc(entry.id())));
        float cooldown = (float) entry.cooldownFraction(now);
        float fill = -1.0F;
        if (!entry.inactiveReasons().isEmpty()) {
            text.append(" ").append(Component.translatable("anatomica.hud.inactive").withStyle(ChatFormatting.RED));
        } else if (cooldown > 0.0F) {
            text.append(Component.literal(" " + RadialMenu.seconds(entry.cooldownRemaining(now)))
                    .withStyle(ChatFormatting.GRAY));
            fill = cooldown;
        }
        entry.on().ifPresent(value -> text.append(" ").append(RadialMenu.toggleState(value)));
        return new Row(text, fill, COLOR_COOLDOWN);
    }
}
