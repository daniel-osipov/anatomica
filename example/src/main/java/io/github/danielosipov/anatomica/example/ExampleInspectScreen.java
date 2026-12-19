package io.github.danielosipov.anatomica.example;

import io.github.danielosipov.anatomica.api.client.BodyWidget;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/** An API-only screen around {@link BodyWidget}: multi-select, a selection read-out, and release on close. */
public final class ExampleInspectScreen extends Screen {
    private static final int MARGIN = 20;
    private static final int TEXT_COLOR = 0xFFFFFF;
    private static final int HINT_COLOR = 0xA0A0A0;

    private final Entity target;
    private BodyWidget widget;
    private List<ResourceLocation> selected = List.of();

    public ExampleInspectScreen(Entity target) {
        super(Component.translatable("anatomica_example.inspector.title", target.getDisplayName()));
        this.target = target;
    }

    @Override
    protected void init() {
        widget = BodyWidget.create(MARGIN, MARGIN + font.lineHeight * 2, width - 2 * MARGIN,
                height - 2 * MARGIN - font.lineHeight * 3, target);
        widget.setSelectionMode(BodyWidget.SelectionMode.MULTIPLE);
        widget.setSelectedParts(selected); // keeps the selection across a window resize
        widget.setOnSelectionChanged(parts -> selected = List.copyOf(parts));
        addRenderableWidget(widget);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawString(font, title, MARGIN, MARGIN, TEXT_COLOR);
        graphics.drawString(font, Component.translatable("anatomica_example.inspector.hint"), MARGIN,
                MARGIN + font.lineHeight, HINT_COLOR);
        String parts = selected.stream().map(ResourceLocation::getPath).collect(Collectors.joining(", "));
        graphics.drawString(font, Component.translatable("anatomica_example.inspector.selected", parts), MARGIN,
                height - MARGIN - font.lineHeight + 2, TEXT_COLOR);
    }

    @Override
    public boolean isPauseScreen() {
        return false; // a paused integrated server would stop syncing the inspected body
    }

    @Override
    public void removed() {
        widget.release();
    }
}
