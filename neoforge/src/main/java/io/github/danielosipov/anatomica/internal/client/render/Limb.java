package io.github.danielosipov.anatomica.internal.client.render;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.RenderBone;
import java.util.Optional;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;

/**
 * The bones of a humanoid model that Anatomica can redraw, with their body part and outer layer. Head and torso only
 * change with the whole skin (Spec 11.7).
 */
enum Limb {
    HEAD(CoreIds.HEAD, RenderBone.HEAD),
    TORSO(CoreIds.TORSO, RenderBone.BODY),
    LEFT_ARM(CoreIds.LEFT_ARM, RenderBone.LEFT_ARM),
    RIGHT_ARM(CoreIds.RIGHT_ARM, RenderBone.RIGHT_ARM),
    LEFT_LEG(CoreIds.LEFT_LEG, RenderBone.LEFT_LEG),
    RIGHT_LEG(CoreIds.RIGHT_LEG, RenderBone.RIGHT_LEG);

    final AnatomicaId partId;
    final RenderBone renderBone;

    Limb(AnatomicaId partId, RenderBone renderBone) {
        this.partId = partId;
        this.renderBone = renderBone;
    }

    static Optional<Limb> of(RenderBone bone) {
        for (Limb limb : values()) {
            if (limb.renderBone == bone) {
                return Optional.of(limb);
            }
        }
        return Optional.empty();
    }

    ModelPart bone(HumanoidModel<?> model) {
        return switch (this) {
            case HEAD -> model.head;
            case TORSO -> model.body;
            case LEFT_ARM -> model.leftArm;
            case RIGHT_ARM -> model.rightArm;
            case LEFT_LEG -> model.leftLeg;
            case RIGHT_LEG -> model.rightLeg;
        };
    }

    /** The outer layer; of most mob models only the head has one. */
    Optional<ModelPart> outer(HumanoidModel<?> model) {
        return this == HEAD ? Optional.of(model.hat)
                : model instanceof PlayerModel<?> player ? Optional.of(playerOuter(player)) : Optional.empty();
    }

    /** Every limb of a player model has an outer layer. */
    ModelPart playerOuter(PlayerModel<?> model) {
        return switch (this) {
            case HEAD -> model.hat;
            case TORSO -> model.jacket;
            case LEFT_ARM -> model.leftSleeve;
            case RIGHT_ARM -> model.rightSleeve;
            case LEFT_LEG -> model.leftPants;
            case RIGHT_LEG -> model.rightPants;
        };
    }
}
