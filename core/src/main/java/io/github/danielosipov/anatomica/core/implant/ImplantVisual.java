package io.github.danielosipov.anatomica.core.implant;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The optional {@code visual} block of an implant (Spec 11.2/11.3). Only implants with one are synced to other
 * players; an empty block makes the implant visible to mod render layers without drawing anything itself.
 *
 * @param texture 64×64 player-skin-format texture for a replacement of a visible limb
 * @param armModel limb geometry {@code texture} is drawn on
 * @param outerLayer whether the texture's outer (sleeve/pants) layer is drawn as well
 * @param cuboids boxes drawn on the host bone, keyed by cuboid ID
 */
public record ImplantVisual(
        Optional<AnatomicaId> texture,
        ArmModel armModel,
        boolean outerLayer,
        Map<String, CuboidSpec> cuboids
) {
    public static final ImplantVisual EMPTY = new ImplantVisual(Optional.empty(), ArmModel.WEARER, true, Map.of());

    public ImplantVisual {
        Objects.requireNonNull(texture, "texture");
        Objects.requireNonNull(armModel, "armModel");
        cuboids = Collections.unmodifiableMap(new LinkedHashMap<>(cuboids));
    }
}
