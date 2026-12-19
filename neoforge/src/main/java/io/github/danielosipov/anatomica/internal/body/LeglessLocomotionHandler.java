package io.github.danielosipov.anatomica.internal.body;

import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.HitboxConfig;
import io.github.danielosipov.anatomica.core.body.HoppingConfig;
import io.github.danielosipov.anatomica.core.body.LocomotionPolicy;
import io.github.danielosipov.anatomica.core.body.LocomotionPolicy.HopImpulse;
import io.github.danielosipov.anatomica.core.body.LocomotionPolicy.LocomotionDecision;
import io.github.danielosipov.anatomica.core.body.LocomotionPolicy.LocomotionPose;
import io.github.danielosipov.anatomica.core.body.LocomotionPolicy.ScaledDimensions;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.deficit.DeficitAccess;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Production data-driven port of Spike 1: legless per-pose hitbox x {@code scale},
 * {@code setForcedPose} 1-block tunnel clearance, crawl speed, and low-hop impulses.
 */
public final class LeglessLocomotionHandler {
    public static final ResourceLocation SPEED_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "legless_speed");
    public static final ResourceLocation JUMP_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "legless_jump");

    private static final Map<Player, Pose> OWNED_FORCED_POSES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private LeglessLocomotionHandler() {}

    public static boolean isLegless(Player player) {
        BodyAppearance appearance = AnatomicaRuntime.body().resolveAppearance(player);
        return appearance.legless();
    }

    public static EntityDimensions leglessDimensions(HitboxConfig config, Pose pose, float scale) {
        ScaledDimensions scaled = LocomotionPolicy.scaledDimensions(config, pose.name().toLowerCase(Locale.ROOT), scale);
        return EntityDimensions.scalable(scaled.width(), scaled.height())
                .withEyeHeight(scaled.eyeHeight());
    }

    public static void onEntitySize(EntityEvent.Size event) {
        if (event.getEntity() instanceof Mob mob) {
            onMobSize(event, mob);
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!isLegless(player)) {
            return;
        }
        Pose pose = event.getPose();
        if (pose == Pose.SLEEPING) {
            return;
        }
        HitboxConfig hitbox = AnatomicaRuntime.body().dataPack(player.level().isClientSide()).model(ModelSections.HITBOX);
        float scale = (float) player.getAttributeValue(Attributes.SCALE);
        event.setNewSize(leglessDimensions(hitbox, pose, scale));
    }

    /** Legless mobs only get shorter: no forced pose, no speed change (Spec 4.1). */
    private static void onMobSize(EntityEvent.Size event, Mob mob) {
        if (!BodyHolders.hasBody(mob) || event.getPose() == Pose.SLEEPING
                || !AnatomicaRuntime.body().resolveAppearance(mob).legless()) {
            return;
        }
        EntityDimensions full = event.getNewSize();
        ScaledDimensions legless = LocomotionPolicy.leglessMobDimensions(
                AnatomicaRuntime.body().dataPack(mob.level().isClientSide()).model(ModelSections.HITBOX),
                full.width(), full.height(), full.eyeHeight());
        // As for players, the default attachments put the seat at the feet: there are no legs to hang down.
        event.setNewSize(EntityDimensions.scalable(legless.width(), legless.height())
                .withEyeHeight(legless.eyeHeight()));
    }

    /** A loaded mob has its body before it joins, but nothing changes its size until then. */
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof Mob mob && BodyHolders.isActive(mob)) {
            mob.refreshDimensions();
        }
    }

    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        updateLeglessPose(player);
        if (!player.level().isClientSide()) {
            reconcile(player);
        }
    }

    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (isSprintBlocked(player) && player.isSprinting()) {
            player.setSprinting(false);
        }
    }

    public static boolean isSprintBlocked(Player player) {
        AnatomicaDataPack data = AnatomicaRuntime.body().dataPack(player.level().isClientSide());
        return !LocomotionPolicy.evaluateModifiers(DeficitAccess.profile(player), data.model(ModelSections.HOPPING),
                isCreativeOrSpectator(player)).allowSprint();
    }

    /**
     * Updates forced pose, reconciles locomotion attributes/sprint state, and refreshes entity dimensions.
     */
    public static void refreshPlayer(Player player) {
        updateLeglessPose(player);
        reconcile(player);
        player.refreshDimensions();
    }

    public static void updateLeglessPose(Player player) {
        boolean specialPose = player.isSpectator()
                || player.isPassenger()
                || player.isFallFlying()
                || player.isSleeping()
                || player.isSwimming()
                || player.isAutoSpinAttack();
        boolean legless = isLegless(player);
        boolean wantsCrouch = player.isShiftKeyDown() && !player.getAbilities().flying;

        boolean standingFits = false;
        boolean crouchingFits = false;
        if (legless && !specialPose) {
            HitboxConfig hitbox = AnatomicaRuntime.body().dataPack(player.level().isClientSide()).model(ModelSections.HITBOX);
            float scale = (float) player.getAttributeValue(Attributes.SCALE);
            EntityDimensions standing = leglessDimensions(hitbox, Pose.STANDING, scale);
            EntityDimensions crouching = leglessDimensions(hitbox, Pose.CROUCHING, scale);
            standingFits = fitsAt(player, player.position(), standing);
            crouchingFits = fitsAt(player, player.position(), crouching);
        }

        Optional<LocomotionPose> desiredPose = LocomotionPolicy.selectForcedPose(
                legless, specialPose, wantsCrouch, standingFits, crouchingFits);
        if (desiredPose.isEmpty()) {
            Pose owned = OWNED_FORCED_POSES.remove(player);
            if (owned != null && player.getForcedPose() == owned) {
                player.setForcedPose(null);
            }
            return;
        }

        Pose chosen = switch (desiredPose.get()) {
            case STANDING -> Pose.STANDING;
            case CROUCHING -> Pose.CROUCHING;
            case SWIMMING -> Pose.SWIMMING;
        };
        OWNED_FORCED_POSES.put(player, chosen);
        if (player.getForcedPose() != chosen) {
            player.setForcedPose(chosen);
        }
        if (player.getPose() != chosen) {
            player.setPose(chosen);
        }
    }

    private static boolean fitsAt(Player player, Vec3 pos, EntityDimensions dims) {
        return player.level().noCollision(player, dims.makeBoundingBox(pos).deflate(1.0E-7));
    }

    public static void onLivingJump(LivingEvent.LivingJumpEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (player.level().isClientSide() == player.isLocalPlayer()) {
            HoppingConfig hopping = AnatomicaRuntime.body().dataPack(player.level().isClientSide()).model(ModelSections.HOPPING);
            Vec3 look = player.getLookAngle();
            HopImpulse impulse = LocomotionPolicy.hopImpulse(
                    isLegless(player),
                    isCreativeOrSpectator(player),
                    hopping,
                    look.x,
                    look.z
            );
            if (!impulse.isZero()) {
                player.push(impulse.x(), 0.0, impulse.z());
            }
        }
    }

    /**
     * Reconciles transient movement-speed and jump-strength modifiers from {@code model/hopping.json}.
     */
    public static void reconcile(Player player) {
        if (player.level().isClientSide()) {
            return;
        }
        AnatomicaDataPack data = AnatomicaRuntime.body().serverDataPack();
        LocomotionDecision decision = LocomotionPolicy.evaluateModifiers(
                DeficitAccess.profile(player), data.model(ModelSections.HOPPING), isCreativeOrSpectator(player));

        if (!decision.allowSprint()) {
            player.setSprinting(false);
        }
        syncTransientMultiplier(
                player.getAttribute(Attributes.MOVEMENT_SPEED),
                SPEED_MODIFIER_ID,
                decision.movementSpeedMultiplier().isPresent()
                        ? decision.movementSpeedMultiplier().getAsDouble()
                        : null
        );
        syncTransientMultiplier(
                player.getAttribute(Attributes.JUMP_STRENGTH),
                JUMP_MODIFIER_ID,
                decision.jumpStrengthMultiplier().isPresent()
                        ? decision.jumpStrengthMultiplier().getAsDouble()
                        : null
        );
    }

    private static void syncTransientMultiplier(
            AttributeInstance attr,
            ResourceLocation id,
            Double desiredAmount
    ) {
        if (attr == null) {
            return;
        }
        if (desiredAmount == null) {
            attr.removeModifier(id);
            return;
        }
        AttributeModifier existing = attr.getModifier(id);
        if (existing != null
                && existing.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
                && Double.compare(existing.amount(), desiredAmount) == 0) {
            return;
        }
        attr.removeModifier(id);
        attr.addTransientModifier(new AttributeModifier(
                id,
                desiredAmount,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
        ));
    }

    public static boolean isCreativeOrSpectator(Player player) {
        return player.isCreative() || player.isSpectator();
    }
}
