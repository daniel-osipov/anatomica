package io.github.danielosipov.anatomica.internal.client;

import io.github.danielosipov.anatomica.internal.body.LeglessLocomotionHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/**
 * Client-only input reconciliation for legless crouch clearance and sprint prevention.
 */
public final class LeglessClientInputHandler {
    private LeglessClientInputHandler() {}

    public static void onMovementInputUpdate(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer localPlayer)) {
            return;
        }
        if (LeglessLocomotionHandler.isSprintBlocked(localPlayer)) {
            localPlayer.sprintTriggerTime = 0;
            if (localPlayer.isSprinting()) {
                localPlayer.setSprinting(false);
            }
            Minecraft.getInstance().options.keySprint.setDown(false);
        }
        if (LeglessLocomotionHandler.isLegless(localPlayer)) {
            // Update forced pose immediately when Shift changes so 0.88 crouch hitbox applies on Tick 1.
            LeglessLocomotionHandler.updateLeglessPose(localPlayer);
            boolean prevMovingSlowly = localPlayer.isMovingSlowly();
            localPlayer.crouching = (localPlayer.getPose() == Pose.CROUCHING);
            if (prevMovingSlowly != localPlayer.isMovingSlowly()) {
                event.getInput().tick(
                        localPlayer.isMovingSlowly(),
                        (float) localPlayer.getAttributeValue(Attributes.SNEAKING_SPEED)
                );
            }
        }
    }
}
