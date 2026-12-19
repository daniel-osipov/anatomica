package io.github.danielosipov.anatomica.internal.data;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.internal.data.AnatomicaDataReloadListener.ResourceManagerSource;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;

class ResourceManagerSourceTest {
    private static final String DIR = "anatomica/implant_patches";

    @Test
    void aFileWithoutANameIsSkippedAndTheOthersStillLoad() {
        Resource json = new Resource(null, () -> new ByteArrayInputStream("{}".getBytes(StandardCharsets.UTF_8)));
        ResourceLocation nameless = ResourceLocation.fromNamespaceAndPath("ex", DIR + "/.json");
        ResourceLocation named = ResourceLocation.fromNamespaceAndPath("ex", DIR + "/sub/ok.json");
        ResourceManager manager = (ResourceManager) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {ResourceManager.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "listResources" -> accepted(args[1], Map.of(nameless, json, named, json));
                    case "listResourceStacks" ->
                            accepted(args[1], Map.of(nameless, List.of(json), named, List.of(json)));
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        ResourceManagerSource source = new ResourceManagerSource(manager);

        assertEquals(Set.of(AnatomicaId.of("ex", "sub/ok")), source.files(DIR).keySet());
        assertEquals(Set.of(AnatomicaId.of("ex", "sub/ok")), source.stacks(DIR).keySet());
    }

    @SuppressWarnings("unchecked") // the filter argument of both list methods
    private static <V> Map<ResourceLocation, V> accepted(Object filter, Map<ResourceLocation, V> files) {
        return files.entrySet().stream().filter(file -> ((Predicate<ResourceLocation>) filter).test(file.getKey()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
