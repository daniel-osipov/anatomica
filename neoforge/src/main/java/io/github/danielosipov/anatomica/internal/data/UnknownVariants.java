package io.github.danielosipov.anatomica.internal.data;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Warns once per reload about a variant its implant does not define; the base definition applies (Spec 5.1). */
public final class UnknownVariants {
    private static final Set<Map.Entry<AnatomicaId, String>> REPORTED = ConcurrentHashMap.newKeySet();

    private UnknownVariants() {}

    public static void check(AnatomicaDataPack pack, AnatomicaId implantId, Optional<String> variant) {
        if (variant.isPresent() && pack.implant(implantId).filter(def -> !def.hasVariant(variant)).isPresent()
                && REPORTED.add(Map.entry(implantId, variant.get()))) {
            AnatomicaMod.LOGGER.warn("Implant '{}' has no variant '{}'; using its base definition", implantId,
                    variant.get());
        }
    }

    static void clear() {
        REPORTED.clear();
    }
}
