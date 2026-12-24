package io.github.danielosipov.anatomica.internal.client.render;

import io.github.danielosipov.anatomica.api.client.BodyPartRenderLayer;
import io.github.danielosipov.anatomica.api.client.RegisterBodyPartLayersEvent;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    /** Names the layers that can never run with {@code pack}, which is otherwise hard to find out. */
    public static void warnAboutIdleLayers(AnatomicaDataPack pack) {
        for (ResourceLocation id : idleLayers(implantLayers.keySet(), pack)) {
            AnatomicaMod.LOGGER.warn("The body part layer for implant '{}' never runs: {}", id,
                    pack.implants().containsKey(IdConvert.toCore(id)) ? "its definition has no \"visual\" block"
                            : "no such implant is loaded");
        }
    }

    static List<ResourceLocation> idleLayers(Set<ResourceLocation> implantIds, AnatomicaDataPack pack) {
        return implantIds.stream().filter(id -> {
            ImplantDefinition definition = pack.implants().get(IdConvert.toCore(id));
            return definition == null || definition.visual().isEmpty()
                    && definition.variants().values().stream().allMatch(variant -> variant.visual().isEmpty());
        }).toList();
    }

    private static Map<ResourceLocation, List<BodyPartRenderLayer>> copy(
            Map<ResourceLocation, List<BodyPartRenderLayer>> source) {
        LinkedHashMap<ResourceLocation, List<BodyPartRenderLayer>> out = new LinkedHashMap<>();
        source.forEach((id, layers) -> out.put(id, List.copyOf(layers)));
        return Collections.unmodifiableMap(out);
    }
}
