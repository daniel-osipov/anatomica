package io.github.danielosipov.anatomica.internal.client.hud;

import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.runtime.ResourceView;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.hud.HudRows;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.client.ability.ClientAbilities;
import io.github.danielosipov.anatomica.internal.content.DisplayNames;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import io.github.danielosipov.anatomica.internal.storage.BodyAttachments;
import io.github.danielosipov.anatomica.internal.storage.OwnerResources;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** Resource bars: those whose {@code hud} setting shows them now and those an implant's {@code hud} block asks for. */
final class ResourcesElement extends RowElement {
    private static final int COLOR_POOL = 0xFF40A0FF;
    private static final int COLOR_ALLOCATION = 0xFF60C060;
    private static final int COLOR_OVERFLOW = 0xFFE05050;

    @Override
    List<Row> rows(BodyView body) {
        LocalPlayer player = Minecraft.getInstance().player;
        OwnerResources synced = player.getData(BodyAttachments.OWNER_RESOURCES);
        Set<AnatomicaId> requested = HudRows.requestedResources(ClientAbilities.pack(),
                player.getData(BodyAttachments.BODY), AnatomicaRuntime.body().evaluate(player));
        List<Row> rows = new ArrayList<>();
        for (ResourceView resource : body.resources().values()) {
            double value = switch (resource) {
                case ResourceView.Pool pool -> pool.current();
                case ResourceView.Allocation allocation -> allocation.used();
            };
            double max = switch (resource) {
                case ResourceView.Pool pool -> pool.max();
                case ResourceView.Allocation allocation -> allocation.max();
            };
            if (!requested.contains(IdConvert.toCore(resource.id())) && !synced.rule(resource.id()).shows(value, max)) {
                continue;
            }
            int color = resource instanceof ResourceView.Pool ? COLOR_POOL : value > max ? COLOR_OVERFLOW
                    : COLOR_ALLOCATION;
            rows.add(new Row(DisplayNames.resource(resource.id()).copy()
                    .append(String.format(Locale.ROOT, " %.0f/%.0f", value, max)),
                    max > 0.0 ? (float) (value / max) : value > 0.0 ? 1.0F : 0.0F, color));
        }
        return rows;
    }
}
