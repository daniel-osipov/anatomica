package io.github.danielosipov.anatomica.internal.client.hud;

import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.client.HudElement;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** A HUD element of text lines with optional bars. */
abstract class RowElement implements HudElement {
    private static final int BAR_WIDTH = 64;
    private static final int BAR_HEIGHT = 2;
    private static final int ROW_GAP = 2;
    private static final int COLOR_TEXT = 0xFFFFFFFF;
    private static final int COLOR_BAR_BACK = 0xFF303030;

    /** One line; {@code fill} in [0, 1] draws a bar under it, a negative value draws none. */
    record Row(Component text, float fill, int barColor) {}

    /** Computed once per frame, when the HUD asks whether the element is visible. */
    private List<Row> rows = List.of();

    abstract List<Row> rows(BodyView body);

    @Override
    public final boolean isVisible(BodyView body) {
        rows = rows(body);
        return !rows.isEmpty();
    }

    @Override
    public final int width(BodyView body) {
        Font font = Minecraft.getInstance().font;
        return Math.max(BAR_WIDTH, rows.stream().mapToInt(row -> font.width(row.text())).max().orElse(0));
    }

    @Override
    public final int height(BodyView body) {
        return rows.size() * rowHeight() - ROW_GAP;
    }

    private static int rowHeight() {
        return Minecraft.getInstance().font.lineHeight + BAR_HEIGHT + ROW_GAP;
    }

    @Override
    public final void render(GuiGraphics g, BodyView body, int x, int y, int width) {
        Font font = Minecraft.getInstance().font;
        // A long notification widens the box; the bars keep their length.
        int barWidth = Math.min(width, width(body));
        for (Row row : rows) {
            g.drawString(font, row.text(), x, y, COLOR_TEXT);
            if (row.fill() >= 0.0F) {
                int barY = y + font.lineHeight;
                g.fill(x, barY, x + barWidth, barY + BAR_HEIGHT, COLOR_BAR_BACK);
                g.fill(x, barY, x + Math.round(barWidth * Math.min(1.0F, row.fill())), barY + BAR_HEIGHT, row.barColor());
            }
            y += rowHeight();
        }
    }
}
