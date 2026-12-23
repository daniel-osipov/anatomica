package io.github.danielosipov.anatomica.internal.deficit;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.deficit.DeficitConsequence;
import io.github.danielosipov.anatomica.core.deficit.DeficitProfile;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.EnderManAngerEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ClientInformationUpdatedEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Enforces the active deficit consequences of players without Mixins (Spec 9.3-9.6, Spike 4). Every handler reads
 * {@link DeficitAccess#enforced}, which is empty in Creative and Spectator. Interaction handlers run on both sides,
 * so the client predicts what the server decides.
 */
public final class DeficitEnforcement {
    /** Players who turned the automatic main-arm swap off in their client config (Spec 9.3). */
    private static final Set<UUID> AUTO_MAIN_ARM_OFF = ConcurrentHashMap.newKeySet();
    /**
     * The main arm each client asked for. {@code ServerPlayer#clientInformation()} reads the entity's current arm, so
     * after a swap it no longer knows the preference; it is recorded when first seen (login, before any swap) and from
     * every client options update.
     */
    private static final Map<UUID, HumanoidArm> PREFERRED_ARM = new ConcurrentHashMap<>();
    private static final Map<UUID, FoodSnapshot> PRE_EAT_FOOD = new ConcurrentHashMap<>();
    /** Players last seen in Creative or Spectator, to refresh effects the tick suspension starts or ends. */
    private static final Set<UUID> SUSPENDED = ConcurrentHashMap.newKeySet();
    private static final ThreadLocal<Boolean> HEADBUTTING = ThreadLocal.withInitial(() -> false);

    private record FoodSnapshot(int foodLevel, float saturationLevel) {}

    private DeficitEnforcement() {}

    /** Records the client's {@code auto_main_arm} preference and applies it at once. */
    public static void setAutoMainArm(ServerPlayer player, boolean enabled) {
        if (enabled) {
            AUTO_MAIN_ARM_OFF.remove(player.getUUID());
        } else {
            AUTO_MAIN_ARM_OFF.add(player.getUUID());
        }
        reconcileMainArm(player, DeficitAccess.enforced(player));
    }

    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        AUTO_MAIN_ARM_OFF.remove(event.getEntity().getUUID());
        PREFERRED_ARM.remove(event.getEntity().getUUID());
        PRE_EAT_FOOD.remove(event.getEntity().getUUID());
        SUSPENDED.remove(event.getEntity().getUUID());
    }

    /** Server tick: suspension changes, main arm and locked equipment slots. */
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive()) {
            return;
        }
        boolean suspended = DeficitAccess.suspended(player);
        if (suspended ? SUSPENDED.add(player.getUUID()) : SUSPENDED.remove(player.getUUID())) {
            AnatomicaRuntime.body().refreshAndSyncOwner(player);
        }
        DeficitProfile profile = DeficitAccess.enforced(player);
        reconcileMainArm(player, profile);
        ejectLockedSlots(player, profile);
    }

    /** Applies the body's current consequences at once; called after every committed body change. */
    public static void refresh(ServerPlayer player) {
        DeficitProfile profile = DeficitAccess.enforced(player);
        reconcileMainArm(player, profile);
        ejectLockedSlots(player, profile);
        if (profile.noNutrition().isPresent()) {
            player.removeEffect(MobEffects.SATURATION);
        }
    }

    /** Vanilla resets the main arm from the client's options; restore the forced one. */
    public static void onClientInformationUpdated(ClientInformationUpdatedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PREFERRED_ARM.put(player.getUUID(), event.getUpdatedInformation().mainHand());
            reconcileMainArm(player, DeficitAccess.enforced(player));
        }
    }

    static void reconcileMainArm(ServerPlayer player, DeficitProfile profile) {
        HumanoidArm desired = PREFERRED_ARM.computeIfAbsent(player.getUUID(), id -> player.clientInformation().mainHand());
        if (!AUTO_MAIN_ARM_OFF.contains(player.getUUID()) && profile.missingHands().size() == 1) {
            desired = profile.missingHands().contains(DeficitConsequence.Side.LEFT) ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
        }
        if (player.getMainArm() != desired) {
            player.setMainArm(desired);
        }
    }

    /** Moves items out of locked slots into the inventory, or drops them when it is full (Spec 9.9). */
    static void ejectLockedSlots(ServerPlayer player, DeficitProfile profile) {
        for (DeficitConsequence.EquipmentSlot locked : profile.lockedSlots()) {
            EquipmentSlot slot = toMc(locked);
            ItemStack worn = player.getItemBySlot(slot);
            if (worn.isEmpty()) {
                continue;
            }
            player.setItemSlot(slot, ItemStack.EMPTY);
            if (!player.getInventory().add(worn)) {
                player.drop(worn, false);
            }
        }
    }

    private static EquipmentSlot toMc(DeficitConsequence.EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> EquipmentSlot.HEAD;
            case CHEST -> EquipmentSlot.CHEST;
            case LEGS -> EquipmentSlot.LEGS;
            case FEET -> EquipmentSlot.FEET;
            case OFFHAND -> EquipmentSlot.OFFHAND;
        };
    }

    /** Armless or one-handed with a two-handed item: no item use (Spec 9.3, 9.4). */
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (blocksItemUse(event.getEntity(), event.getItemStack())) {
            event.setCanceled(true);
        }
    }

    /**
     * Armless players still open doors and press buttons; only the item use is suppressed (Spec 9.4). Without
     * digestion a cake cannot be eaten: it has no effects to keep, so a bite would only waste a slice (Spec 9.5).
     */
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (blocksItemUse(event.getEntity(), event.getItemStack())) {
            event.setUseItem(TriState.FALSE);
        }
        Block block = event.getLevel().getBlockState(event.getPos()).getBlock();
        if ((block instanceof CakeBlock || block instanceof CandleCakeBlock)
                && DeficitAccess.enforced(event.getEntity()).noNutrition().isPresent()) {
            event.setUseBlock(TriState.FALSE);
        }
    }

    /** Who sees nothing cannot stare at an Enderman (Spec 9.10). */
    public static void onEnderManAnger(EnderManAngerEvent event) {
        if (DeficitAccess.sight(event.getPlayer()).isBlind()) {
            event.setCanceled(true);
        }
    }

    /** The Saturation effect is nutrition and nothing else, so it does not apply without digestion (Spec 9.5). */
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        if (event.getEntity() instanceof Player player && event.getEffectInstance().is(MobEffects.SATURATION)
                && DeficitAccess.enforced(player).noNutrition().isPresent()) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    public static void onUseItemStart(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (blocksItemUse(player, event.getItem())) {
            event.setCanceled(true);
            return;
        }
        DeficitProfile profile = DeficitAccess.enforced(player);
        if (profile.noNutrition().isPresent() && isFood(player, event.getItem())) {
            if (profile.noNutrition().get().blockEating()) {
                event.setCanceled(true);
            } else {
                snapshotFood(player);
            }
        }
    }

    /** Snapshot again on the last tick: hunger may have drained since eating began. */
    public static void onUseItemTick(LivingEntityUseItemEvent.Tick event) {
        if (event.getEntity() instanceof Player player && event.getDuration() <= 1
                && DeficitAccess.enforced(player).noNutrition().isPresent() && isFood(player, event.getItem())) {
            snapshotFood(player);
        }
    }

    /** Clamps food back to the snapshot: effects of the food (golden apples) still apply (Spec 9.5). */
    public static void onUseItemFinish(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        FoodSnapshot snap = PRE_EAT_FOOD.remove(player.getUUID());
        if (snap == null || DeficitAccess.enforced(player).noNutrition().isEmpty()) {
            return;
        }
        FoodData food = player.getFoodData();
        if (food.getFoodLevel() > snap.foodLevel()) {
            food.setFoodLevel(snap.foodLevel());
        }
        if (food.getSaturationLevel() > snap.saturationLevel()) {
            food.setSaturation(snap.saturationLevel());
        }
    }

    private static void snapshotFood(Player player) {
        if (player.level().isClientSide()) {
            return;
        }
        FoodData food = player.getFoodData();
        PRE_EAT_FOOD.put(player.getUUID(), new FoodSnapshot(food.getFoodLevel(), food.getSaturationLevel()));
    }

    private static boolean isFood(Player player, ItemStack stack) {
        return stack.getFoodProperties(player) != null;
    }

    /** Armless attacks become a flat headbutt (Spec 9.4); re-entrancy guarded against the nested hurt. */
    public static void onAttackEntity(AttackEntityEvent event) {
        if (HEADBUTTING.get()) {
            return;
        }
        Player player = event.getEntity();
        DeficitProfile profile = DeficitAccess.enforced(player);
        if (profile.armless().isEmpty()) {
            return;
        }
        event.setCanceled(true);
        if (!player.level().isClientSide()) {
            HEADBUTTING.set(true);
            try {
                event.getTarget().hurt(player.damageSources().playerAttack(player),
                        profile.armless().get().headbuttDamage());
                player.resetAttackStrengthTicker();
            } finally {
                HEADBUTTING.set(false);
            }
        }
    }

    /**
     * Armless players pick items up into the mouth slot only (Spec 9.4). Vanilla's {@code Inventory#add} chooses the
     * slot itself (selected slot, offhand, first matching stack, first free slot) and spills overflow into further
     * slots, so a pickup is allowed only when that routing puts the whole stack into the mouth slot.
     */
    public static void onItemPickup(ItemEntityPickupEvent.Pre event) {
        DeficitProfile profile = DeficitAccess.enforced(event.getPlayer());
        if (profile.armless().isEmpty()) {
            return;
        }
        if (!landsInMouth(event.getPlayer().getInventory(), profile.armless().get().mouthSlot(),
                event.getItemEntity().getItem())) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    private static boolean landsInMouth(Inventory inventory, int mouthSlot, ItemStack incoming) {
        if (incoming.isEmpty()) {
            return false;
        }
        int target = inventory.getSlotWithRemainingSpace(incoming);
        if (target == -1) {
            target = inventory.getFreeSlot();
        }
        if (target != mouthSlot) {
            return false;
        }
        ItemStack mouth = inventory.getItem(mouthSlot);
        int room = inventory.getMaxStackSize(mouth.isEmpty() ? incoming : mouth) - mouth.getCount();
        return incoming.getCount() <= room;
    }

    /** A Totem in a missing hand cannot save anyone (Spec 9.8). */
    public static void onUseTotem(LivingUseTotemEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        DeficitProfile profile = DeficitAccess.enforced(player);
        if (profile.armless().isPresent()) {
            event.setCanceled(true);
            return;
        }
        HumanoidArm arm = event.getHandHolding() == InteractionHand.MAIN_HAND
                ? player.getMainArm() : player.getMainArm().getOpposite();
        DeficitConsequence.Side side = arm == HumanoidArm.LEFT ? DeficitConsequence.Side.LEFT : DeficitConsequence.Side.RIGHT;
        if (profile.missingHands().contains(side)) {
            event.setCanceled(true);
        }
    }

    private static boolean blocksItemUse(Player player, ItemStack stack) {
        DeficitProfile profile = DeficitAccess.enforced(player);
        if (profile.armless().isPresent()) {
            return !stack.isEmpty();
        }
        if (profile.missingHands().isEmpty() || stack.isEmpty()) {
            return false;
        }
        for (AnatomicaId tag : profile.twoHandedTags()) {
            if (stack.is(TagKey.<Item>create(Registries.ITEM, IdConvert.toMc(tag)))) {
                return true;
            }
        }
        return false;
    }
}
