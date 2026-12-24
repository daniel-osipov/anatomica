package io.github.danielosipov.anatomica.internal.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.DatapackSections;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class IdleLayersTest {
    /** Both mistakes are silent otherwise: a misspelled ID, and a definition without {@code visual}. */
    @Test
    void namesLayersThatNeverRun() {
        AnatomicaId plain = AnatomicaId.of("ex", "plain");
        AnatomicaDataPack pack = AnatomicaDataPack.builtInDefault().with(DatapackSections.IMPLANTS,
                Map.of(plain, ImplantDefinition.builder(plain, ImplantKind.EXTENSION).build()));
        ResourceLocation known = ResourceLocation.fromNamespaceAndPath("ex", "plain");
        ResourceLocation typo = ResourceLocation.fromNamespaceAndPath("ex", "plian");
        assertEquals(List.of(known, typo), BodyLayerRegistry.idleLayers(new LinkedHashSet<>(List.of(known, typo)), pack));
        assertEquals(List.of(), BodyLayerRegistry.idleLayers(Set.of(), pack));
    }
}
