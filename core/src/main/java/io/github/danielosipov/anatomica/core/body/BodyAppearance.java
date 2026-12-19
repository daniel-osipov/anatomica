package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Public-only body appearance projection synced to other tracking clients (Spec 15.2).
 * Never contains internal organs, markers, or implants without a {@code visual} block.
 *
 * @param legless whether the holder has the legless hitbox; gameplay-relevant, so concealment never changes it
 * @param visibleImplants active implants with a {@code visual} block, in install order
 * @param skinless whether the holder is drawn with the muscle texture (Spec 11.7)
 * @param lowered whether the model is drawn lower because it stands on no legs; differs from {@code legless} only
 *                while a leg is concealed
 */
public record BodyAppearance(
        Map<AnatomicaId, VisiblePartAppearance> visibleParts,
        boolean legless,
        List<VisibleImplantAppearance> visibleImplants,
        boolean skinless,
        boolean lowered
) {
    public BodyAppearance {
        Objects.requireNonNull(visibleParts, "visibleParts");
        visibleParts = Collections.unmodifiableMap(new LinkedHashMap<>(visibleParts));
        visibleImplants = List.copyOf(visibleImplants);
    }

    /** An appearance with skin, whose model offset follows {@code legless}. */
    public BodyAppearance(Map<AnatomicaId, VisiblePartAppearance> visibleParts, boolean legless,
            List<VisibleImplantAppearance> visibleImplants) {
        this(visibleParts, legless, visibleImplants, false, legless);
    }

    /** An appearance without visible implants. */
    public BodyAppearance(Map<AnatomicaId, VisiblePartAppearance> visibleParts, boolean legless) {
        this(visibleParts, legless, List.of());
    }

    public boolean isPartMissing(AnatomicaId partId) {
        Objects.requireNonNull(partId, "partId");
        VisiblePartAppearance part = visibleParts.get(partId);
        return part != null && part.state() == CorePartState.MISSING;
    }

    public static BodyAppearance naturalDefault(BodySchema schema) {
        Objects.requireNonNull(schema, "schema");
        Map<AnatomicaId, VisiblePartAppearance> visible = new LinkedHashMap<>();
        for (PartDefinition def : schema.visibleParts().values()) {
            visible.put(def.id(), VisiblePartAppearance.NATURAL);
        }
        return new BodyAppearance(visible, false);
    }
}
