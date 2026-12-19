package io.github.danielosipov.anatomica.api.client;

import java.util.Map;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.Event;
import net.neoforged.fml.event.IModBusEvent;
import org.jetbrains.annotations.ApiStatus;

/**
 * Fired once on the mod event bus during client setup, on the physical client only, so mods can register
 * {@link HudElement}s.
 */
public final class RegisterHudElementsEvent extends Event implements IModBusEvent {
    /** Weight of Anatomica's ability rows. */
    public static final int ABILITIES_WEIGHT = 0;
    /** Weight of Anatomica's resource bars. */
    public static final int RESOURCES_WEIGHT = 100;
    /** Weight of notifications, which come last. */
    public static final int NOTIFICATIONS_WEIGHT = 1000;

    private final Map<ResourceLocation, Registration> elements;

    /**
     * A registered element.
     *
     * @param element the element
     * @param weight its position in the box
     */
    @ApiStatus.Internal
    public record Registration(HudElement element, int weight) {}

    /**
     * Creates the event. Only Anatomica fires it; registered elements are written into the given map.
     *
     * @param elements receives element ID to registration
     */
    @ApiStatus.Internal
    public RegisterHudElementsEvent(Map<ResourceLocation, Registration> elements) {
        this.elements = Objects.requireNonNull(elements, "elements");
    }

    /**
     * Registers an element.
     *
     * @param id a unique ID in the mod's namespace
     * @param weight lighter elements are higher in the box, see {@link #ABILITIES_WEIGHT}, {@link #RESOURCES_WEIGHT}
     *        and {@link #NOTIFICATIONS_WEIGHT}; equal weights are ordered by ID
     * @param element the element
     * @throws IllegalArgumentException if the ID is already registered
     */
    public void register(ResourceLocation id, int weight, HudElement element) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(element, "element");
        if (elements.putIfAbsent(id, new Registration(element, weight)) != null) {
            throw new IllegalArgumentException("HUD element '" + id + "' is already registered");
        }
    }
}
