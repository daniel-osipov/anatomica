package io.github.danielosipov.anatomica.api.client;

import io.github.danielosipov.anatomica.api.inspection.InspectionService;
import io.github.danielosipov.anatomica.api.procedure.ValidationMessage;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.SequencedSet;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.ApiStatus;

/**
 * A GUI widget that shows a body on a rotatable 3D model with a part list and a detail panel (Spec 13).
 *
 * <p>The target is a player or a corpse. The local player's own body is always shown in full. Any other body is
 * shown in full only while the server keeps an inspection open for this client (see {@link InspectionService});
 * otherwise only its outside appearance is known.
 *
 * <p>Interaction: drag to rotate, scroll over the model to zoom. Click a part on the model or in the list to select
 * it; clicking a selected part deselects it; a click on empty space clears the selection. In
 * {@link SelectionMode#MULTIPLE}, Shift+click adds a part. Selection happens on mouse release, so a drag never
 * changes it. Organs inside the head or torso are listed under it once it is selected.
 *
 * {@snippet :
 * BodyWidget widget = BodyWidget.create(left, top, 300, 200, target);
 * widget.setSelectionMode(BodyWidget.SelectionMode.MULTIPLE);
 * widget.setOnSelectionChanged(parts -> updateButtons(parts));
 * addRenderableWidget(widget);
 * // in Screen#removed():
 * widget.release();
 * }
 *
 * <p>Only load this class on the physical client.
 */
@ApiStatus.Experimental
public abstract class BodyWidget extends AbstractWidget {
    private static volatile Factory factory;

    /**
     * Whether Shift+click may build a selection of several parts.
     */
    public enum SelectionMode {
        /** At most one part is selected (default). */
        SINGLE,
        /** Shift+click adds parts to the selection. */
        MULTIPLE
    }

    /**
     * Creates the widget frame; use {@link #create(int, int, int, int, Entity)}.
     *
     * @param x left edge
     * @param y top edge
     * @param width width in GUI pixels
     * @param height height in GUI pixels
     * @param message narration title
     */
    protected BodyWidget(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    /**
     * Creates a body widget for a player or corpse.
     *
     * @param x left edge
     * @param y top edge
     * @param width width in GUI pixels
     * @param height height in GUI pixels
     * @param target the player or corpse to show
     * @return a new widget
     * @throws IllegalArgumentException if the target has no body
     * @throws IllegalStateException if Anatomica's client is not loaded
     */
    public static BodyWidget create(int x, int y, int width, int height, Entity target) {
        Objects.requireNonNull(target, "target");
        Factory current = factory;
        if (current == null) {
            throw new IllegalStateException("Anatomica's client is not loaded");
        }
        return current.create(x, y, width, height, target);
    }

    /**
     * Returns the shown entity.
     *
     * @return the player or corpse this widget shows
     */
    public abstract Entity target();

    /**
     * Returns the selection mode.
     *
     * @return the current selection mode
     */
    public abstract SelectionMode selectionMode();

    /**
     * Sets the selection mode; switching to {@link SelectionMode#SINGLE} keeps only the most recently selected part.
     *
     * @param mode the new mode
     */
    public abstract void setSelectionMode(SelectionMode mode);

    /**
     * Returns the selected parts.
     *
     * @return an immutable copy of the selected part IDs, in selection order
     */
    public abstract SequencedSet<ResourceLocation> selectedParts();

    /**
     * Replaces the selection without notifying the selection listener.
     *
     * @param parts the part IDs to select
     * @throws IllegalArgumentException if several parts are given in {@link SelectionMode#SINGLE}
     */
    public abstract void setSelectedParts(Collection<ResourceLocation> parts);

    /**
     * Sets the listener called after the user changes the selection.
     *
     * @param listener receives the new selection, in selection order
     */
    public abstract void setOnSelectionChanged(Consumer<SequencedSet<ResourceLocation>> listener);

    /**
     * Marks parts with an extra outline, independent of the selection (for example the parts a planned procedure
     * touches).
     *
     * @param parts the part IDs to highlight; empty clears
     */
    public abstract void setHighlightedParts(Set<ResourceLocation> parts);

    /**
     * Shows these validation messages instead of the ones the server sent with the inspection.
     *
     * @param messages the messages to show; messages whose arguments name a part are shown with that part
     */
    public abstract void setValidationMessages(List<ValidationMessage> messages);

    /**
     * Goes back to the validation messages the server sends with the inspection.
     */
    public abstract void clearValidationMessages();

    /**
     * Tells the server this client no longer needs the inspection of the target. Call it when the screen closes. The
     * server may also end the inspection on its own (for example when the target moves out of range).
     */
    public abstract void release();

    /**
     * Implemented by Anatomica's client.
     */
    @ApiStatus.Internal
    @FunctionalInterface
    public interface Factory {
        /**
         * Creates a widget.
         *
         * @param x left edge
         * @param y top edge
         * @param width width
         * @param height height
         * @param target the shown entity
         * @return the widget
         */
        BodyWidget create(int x, int y, int width, int height, Entity target);
    }

    /**
     * Registers Anatomica's widget implementation; called once by Anatomica's client.
     *
     * @param widgetFactory the implementation
     */
    @ApiStatus.Internal
    public static void setFactory(Factory widgetFactory) {
        factory = Objects.requireNonNull(widgetFactory, "widgetFactory");
    }
}
