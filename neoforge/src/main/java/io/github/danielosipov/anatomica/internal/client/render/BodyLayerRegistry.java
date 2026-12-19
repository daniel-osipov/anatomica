package io.github.danielosipov.anatomica.internal.client.render;

import io.github.danielosipov.anatomica.api.client.BodyPartRenderLayer;
import io.github.danielosipov.anatomica.api.client.RegisterBodyPartLayersEvent;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Mod render layers collected once from {@link RegisterBodyPartLayersEvent} (Spec 17.2).
 */
public final class BodyLayerRegistry {
    private static volatile Map<ResourceLocation, List<BodyPartRenderLayer>> partLayers = Map.of();
    private static volatile Map<ResourceLocation, List<BodyPartRenderLayer>> implantLayers = Map.of();

    private BodyLayerRegistry() {}

    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            Map<ResourceLocation, List<BodyPartRenderLayer>> parts = new LinkedHashMap<>();
            Map<ResourceLocation, List<BodyPartRenderLayer>> implants = new LinkedHashMap<>();
            ModLoader.postEventWrapContainerInModOrder(new RegisterBodyPartLayersEvent(parts, implants));
            partLayers = copy(parts);
            implantLayers = copy(implants);
            AnatomicaMod.LOGGER.debug("Registered body part layers for {} parts and {} implants",
                    partLayers.size(), implantLayers.size());
        });
    }

    public static Map<ResourceLocation, List<BodyPartRenderLayer>> partLayers() {
        return partLayers;
    }

    public static List<BodyPartRenderLayer> implantLayers(ResourceLocation implantId) {
        return implantLayers.getOrDefault(implantId, List.of());
    }

    private static Map<ResourceLocation, List<BodyPartRenderLayer>> copy(
            Map<ResourceLocation, List<BodyPartRenderLayer>> source) {
        LinkedHashMap<ResourceLocation, List<BodyPartRenderLayer>> out = new LinkedHashMap<>();
        source.forEach((id, layers) -> out.put(id, List.copyOf(layers)));
        return Collections.unmodifiableMap(out);
    }
}
