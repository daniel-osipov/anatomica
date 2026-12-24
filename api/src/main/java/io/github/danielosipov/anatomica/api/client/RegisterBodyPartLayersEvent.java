package io.github.danielosipov.anatomica.api.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.Event;
import net.neoforged.fml.event.IModBusEvent;
import org.jetbrains.annotations.ApiStatus;

/**
 * Fired once on the mod event bus during client setup, on the physical client only, so mods can register
 * {@link BodyPartRenderLayer}s. Layers of one bone run in registration order. They also run for mobs that look
 * different from a natural one.
 */
public final class RegisterBodyPartLayersEvent extends Event implements IModBusEvent {
    private final Map<ResourceLocation, List<BodyPartRenderLayer>> partLayers;
    private final Map<ResourceLocation, List<BodyPartRenderLayer>> implantLayers;

    /**
     * Creates the event. Only Anatomica fires it; registered layers are written into the given maps.
     *
     * @param partLayers receives part ID to layers
     * @param implantLayers receives implant ID to layers
     */
    @ApiStatus.Internal
    public RegisterBodyPartLayersEvent(Map<ResourceLocation, List<BodyPartRenderLayer>> partLayers,
            Map<ResourceLocation, List<BodyPartRenderLayer>> implantLayers) {
        this.partLayers = Objects.requireNonNull(partLayers, "partLayers");
        this.implantLayers = Objects.requireNonNull(implantLayers, "implantLayers");
    }

    /**
     * Registers a layer drawn on a body part's bone whenever the part is not missing.
     *
     * @param partId the body part, e.g. {@code anatomica:left_arm} or {@code anatomica:head}
     * @param layer the layer
     */
    public void forPart(ResourceLocation partId, BodyPartRenderLayer layer) {
        Objects.requireNonNull(partId, "partId");
        Objects.requireNonNull(layer, "layer");
        partLayers.computeIfAbsent(partId, k -> new ArrayList<>()).add(layer);
    }

    /**
     * Registers a layer drawn on the host part's bone for every installed instance of an implant. The implant's
     * definition needs a {@code visual} block, which may be empty ({@code "visual": {}}). Without one the layer never runs, for
     * the wearer neither, and the client's log says so.
     *
     * @param implantId the implant definition ID
     * @param layer the layer
     */
    public void forImplant(ResourceLocation implantId, BodyPartRenderLayer layer) {
        Objects.requireNonNull(implantId, "implantId");
        Objects.requireNonNull(layer, "layer");
        implantLayers.computeIfAbsent(implantId, k -> new ArrayList<>()).add(layer);
    }
}
