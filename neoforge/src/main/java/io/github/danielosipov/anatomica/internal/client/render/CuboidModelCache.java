package io.github.danielosipov.anatomica.internal.client.render;

import io.github.danielosipov.anatomica.core.implant.CuboidSpec;
import io.github.danielosipov.anatomica.core.implant.ImplantVisual;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Bakes the JSON cuboids of implant visuals into model parts (Spec 11.3). Keyed by the visual itself, so a datapack
 * reload that changes a visual bakes it anew; cleared on logout.
 */
public final class CuboidModelCache {
    /** One baked cuboid and the texture it samples. */
    public record BakedCuboid(ModelPart part, ResourceLocation texture) {}

    private static final Map<ImplantVisual, List<BakedCuboid>> CACHE = new ConcurrentHashMap<>();

    private CuboidModelCache() {}

    public static List<BakedCuboid> get(ImplantVisual visual) {
        if (visual.cuboids().isEmpty()) {
            return List.of();
        }
        return CACHE.computeIfAbsent(visual, CuboidModelCache::bake);
    }

    public static void clear() {
        CACHE.clear();
    }

    private static List<BakedCuboid> bake(ImplantVisual visual) {
        List<BakedCuboid> out = new ArrayList<>(visual.cuboids().size());
        for (CuboidSpec c : visual.cuboids().values()) {
            MeshDefinition mesh = new MeshDefinition();
            mesh.getRoot().addOrReplaceChild(c.id(),
                    CubeListBuilder.create().texOffs(c.u(), c.v()).addBox(c.id(),
                            c.from().x(), c.from().y(), c.from().z(),
                            c.size().x(), c.size().y(), c.size().z(), new CubeDeformation(c.inflate())),
                    PartPose.offsetAndRotation(c.pivot().x(), c.pivot().y(), c.pivot().z(),
                            c.rotation().x() * Mth.DEG_TO_RAD, c.rotation().y() * Mth.DEG_TO_RAD,
                            c.rotation().z() * Mth.DEG_TO_RAD));
            ModelPart root = LayerDefinition.create(mesh, c.textureWidth(), c.textureHeight()).bakeRoot();
            out.add(new BakedCuboid(root, IdConvert.toMc(c.texture())));
        }
        return List.copyOf(out);
    }
}
