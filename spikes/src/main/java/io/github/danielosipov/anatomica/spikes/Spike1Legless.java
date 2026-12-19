package io.github.danielosipov.anatomica.spikes;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Spike 1: Legless player vertical slice (hitbox per pose x scale, setForcedPose clearance
 * under 1-block roofs, crawl speed, low hop impulse).
 */
public final class Spike1Legless {
    private static final ResourceLocation SPEED_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, "legless_speed");
    private static final ResourceLocation JUMP_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(AnatomicaSpikesMod.MOD_ID, "legless_jump");

    private Spike1Legless() {}

    public static EntityDimensions leglessDimensions(Pose pose, float scale) {
        return switch (pose) {
            case CROUCHING -> EntityDimensions.scalable(0.6F * scale, 0.88F * scale).withEyeHeight(0.72F * scale);
            case SWIMMING, FALL_FLYING, SPIN_ATTACK, DYING ->
                    EntityDimensions.scalable(0.6F * scale, 0.6F * scale).withEyeHeight(0.4F * scale);
            default -> EntityDimensions.scalable(0.6F * scale, 1.125F * scale).withEyeHeight(0.95F * scale);
        };
    }

    public static void onEntitySize(EntityEvent.Size event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        SpikeState state = SpikeState.get(player);
        if (!state.bothLegsMissing()) {
            return;
        }
        float scale = (float) player.getAttributeValue(Attributes.SCALE);
        Pose pose = event.getPose();
        if (pose == Pose.SLEEPING) {
            return;
        }
        event.setNewSize(leglessDimensions(pose, scale));
    }

    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        SpikeState state = SpikeState.get(player);
        updateLeglessPose(player, state);

        if (player.level().isClientSide()) {
            return;
        }
        reconcile(player, state);
        if (state.bothLegsMissing() && !isCreativeOrSpectator(player)) {
            player.setSprinting(false);
        }
    }

    public static void updateLeglessPose(Player player, SpikeState state) {
        boolean specialPose = player.isSpectator()
                || player.isPassenger()
                || player.isFallFlying()
                || player.isSleeping()
                || player.isSwimming()
                || player.isAutoSpinAttack();
        if (!state.bothLegsMissing() || specialPose) {
            if (player.getForcedPose() != null) {
                player.setForcedPose(null);
            }
            return;
        }
        float scale = (float) player.getAttributeValue(Attributes.SCALE);
        EntityDimensions standing = leglessDimensions(Pose.STANDING, scale);
        EntityDimensions crouching = leglessDimensions(Pose.CROUCHING, scale);
        Pose desired = (player.isShiftKeyDown() && !player.getAbilities().flying) ? Pose.CROUCHING : Pose.STANDING;

        Pose chosen;
        if (desired == Pose.STANDING && fitsAt(player, player.position(), standing)) {
            chosen = Pose.STANDING;
        } else if (fitsAt(player, player.position(), crouching)) {
            chosen = Pose.CROUCHING;
        } else {
            chosen = Pose.SWIMMING;
        }

        if (player.getForcedPose() != chosen) {
            player.setForcedPose(chosen);
            player.setPose(chosen);
        }
    }

    private static boolean fitsAt(Player player, Vec3 pos, EntityDimensions dims) {
        return player.level().noCollision(player, dims.makeBoundingBox(pos).deflate(1.0E-7));
    }

    public static void onLivingJump(LivingEvent.LivingJumpEvent event) {
        if (!(event.getEntity() instanceof Player player) || isCreativeOrSpectator(player)) {
            return;
        }
        if (!SpikeState.get(player).bothLegsMissing()) {
            return;
        }
        if (player.level().isClientSide() == player.isLocalPlayer()) {
            Vec3 look = player.getLookAngle();
            Vec3 horiz = new Vec3(look.x, 0.0, look.z);
            if (horiz.lengthSqr() > 1e-4) {
                Vec3 push = horiz.normalize().scale(0.22);
                player.push(push.x, 0.0, push.z);
            }
        }
    }

    public static void reconcile(Player player, SpikeState state) {
        boolean suspended = isCreativeOrSpectator(player);
        var speedAttr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        var jumpAttr = player.getAttribute(Attributes.JUMP_STRENGTH);

        if (speedAttr != null) {
            speedAttr.removeModifier(SPEED_MODIFIER_ID);
            if (!suspended) {
                if (state.bothLegsMissing()) {
                    speedAttr.addTransientModifier(new AttributeModifier(
                            SPEED_MODIFIER_ID, -0.65, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                } else if (state.missingLeftLeg() ^ state.missingRightLeg()) {
                    speedAttr.addTransientModifier(new AttributeModifier(
                            SPEED_MODIFIER_ID, -0.35, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                }
            }
        }
        if (jumpAttr != null) {
            jumpAttr.removeModifier(JUMP_MODIFIER_ID);
            if (!suspended && state.bothLegsMissing()) {
                jumpAttr.addTransientModifier(new AttributeModifier(
                        JUMP_MODIFIER_ID, -0.35, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
    }

    static boolean isCreativeOrSpectator(Player player) {
        return player.isCreative() || player.isSpectator();
    }
}
