package io.github.danielosipov.anatomica.spikes;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ClientInformationUpdatedEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Spike 4 (server/common): 0-Mixin deficits (server-side main-hand swap, armless mouth slot +
 * flat-1 headbutt + empty-hand block interact, two-handed block, BreakSpeed, no_digestion, Blindness).
 */
public final class Spike4Deficits {
    private static final int MOUTH_SLOT = 0;
    private static final Map<UUID, FoodSnapshot> PRE_EAT_FOOD = new HashMap<>();
    private static boolean headbuttInProgress = false;

    private record FoodSnapshot(int foodLevel, float saturationLevel) {}

    private Spike4Deficits() {}

    public static void onClientInfoUpdated(ClientInformationUpdatedEvent event) {
        Player player = event.getEntity();
        HumanoidArm clientChoice = event.getUpdatedInformation().mainHand();
        SpikeState state = SpikeState.get(player);
        if (state.preferredMainArm() != clientChoice) {
            state = state.withPreferredMainArm(clientChoice);
            player.setData(SpikeState.ATTACHMENT, state);
        }
        reconcileMainArm(player, state);
    }

    public static void reconcileMainArm(Player player, SpikeState state) {
        if (Spike1Legless.isCreativeOrSpectator(player)) {
            player.setMainArm(state.preferredMainArm());
            return;
        }
        if (state.exactlyOneArmMissing()) {
            player.setMainArm(state.missingLeftArm() ? HumanoidArm.RIGHT : HumanoidArm.LEFT);
        } else {
            player.setMainArm(state.preferredMainArm());
        }
    }

    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        if (player.level().isClientSide()) {
            return;
        }
        reconcileMainArm(player, SpikeState.get(player));
    }

    public static void onItemPickupPre(ItemEntityPickupEvent.Pre event) {
        Player player = event.getPlayer();
        if (Spike1Legless.isCreativeOrSpectator(player)) {
            return;
        }
        if (!SpikeState.get(player).bothArmsMissing()) {
            return;
        }
        ItemStack mouth = player.getInventory().getItem(MOUTH_SLOT);
        ItemStack incoming = event.getItemEntity().getItem();
        boolean fitsMouth = mouth.isEmpty()
                || (ItemStack.isSameItemSameComponents(mouth, incoming)
                        && mouth.getCount() < mouth.getMaxStackSize());
        if (!fitsMouth) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    public static void onAttackEntity(AttackEntityEvent event) {
        if (headbuttInProgress) {
            return;
        }
        Player player = event.getEntity();
        if (Spike1Legless.isCreativeOrSpectator(player) || !SpikeState.get(player).bothArmsMissing()) {
            return;
        }
        event.setCanceled(true);
        if (!player.level().isClientSide()) {
            headbuttInProgress = true;
            try {
                event.getTarget().hurt(player.damageSources().playerAttack(player), 1.0F);
            } finally {
                headbuttInProgress = false;
            }
        }
    }

    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        if (Spike1Legless.isCreativeOrSpectator(player)) {
            return;
        }
        SpikeState state = SpikeState.get(player);
        if (state.bothArmsMissing() || (state.exactlyOneArmMissing() && isTwoHanded(event.getItemStack()))) {
            event.setCanceled(true);
        }
    }

    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (Spike1Legless.isCreativeOrSpectator(player)) {
            return;
        }
        SpikeState state = SpikeState.get(player);
        if (state.bothArmsMissing()) {
            // Allow empty-hand block interaction (doors, buttons, surgery tables) while suppressing item use.
            event.setUseItem(TriState.FALSE);
        } else if (state.exactlyOneArmMissing() && isTwoHanded(event.getItemStack())) {
            event.setUseItem(TriState.FALSE);
        }
    }

    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        if (Spike1Legless.isCreativeOrSpectator(player)) {
            return;
        }
        SpikeState state = SpikeState.get(player);
        if (state.bothArmsMissing()) {
            event.setNewSpeed(event.getOriginalSpeed() * 0.2F);
        } else if (state.exactlyOneArmMissing()) {
            event.setNewSpeed(event.getOriginalSpeed() * 0.5F);
        }
    }

    public static void onUseItemStart(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player) || Spike1Legless.isCreativeOrSpectator(player)) {
            return;
        }
        SpikeState state = SpikeState.get(player);
        if (state.bothArmsMissing() || (state.exactlyOneArmMissing() && isTwoHanded(event.getItem()))) {
            event.setCanceled(true);
            return;
        }
        if (state.missingDigestion() && event.getItem().getFoodProperties(player) != null) {
            FoodData food = player.getFoodData();
            PRE_EAT_FOOD.put(player.getUUID(), new FoodSnapshot(food.getFoodLevel(), food.getSaturationLevel()));
        }
    }

    public static void onUseItemTick(LivingEntityUseItemEvent.Tick event) {
        if (!(event.getEntity() instanceof Player player) || Spike1Legless.isCreativeOrSpectator(player)) {
            return;
        }
        if (SpikeState.get(player).missingDigestion()
                && event.getItem().getFoodProperties(player) != null
                && event.getDuration() <= 1) {
            FoodData food = player.getFoodData();
            PRE_EAT_FOOD.put(player.getUUID(), new FoodSnapshot(food.getFoodLevel(), food.getSaturationLevel()));
        }
    }

    public static void onUseItemFinish(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        FoodSnapshot snap = PRE_EAT_FOOD.remove(player.getUUID());
        if (snap == null || !SpikeState.get(player).missingDigestion() || Spike1Legless.isCreativeOrSpectator(player)) {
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

    private static boolean isTwoHanded(ItemStack stack) {
        return stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem;
    }
}
