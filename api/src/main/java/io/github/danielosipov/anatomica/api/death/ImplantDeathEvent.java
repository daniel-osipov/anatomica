package io.github.danielosipov.anatomica.api.death;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;

/**
 * Fired on the game event bus, server-side, once per installed implant when its holder dies, before the body is
 * routed (Spec 16.1). Change {@link #setRouting(DeathRouting) the routing}, or add partial drops: items that leave the
 * body while the implant itself follows its routing. Partial drops go into the corpse if one is spawned, and drop at
 * the death position otherwise; a death in the Void loses them.
 *
 * <p>An implant installed in a slot of a leaving implant leaves with it, whatever its own routing says. A kept
 * replacement that would leave a vital deficit rule active on the respawned body (a heart without
 * {@code circulation}) leaves as if routed {@link DeathRouting#CORPSE}, whatever this event set, and the natural part
 * comes back.
 *
 * <p>It also fires for a mob with a body, but only if the {@code doMobLoot} game rule lets mobs drop loot. A mob leaves no
 * corpse and does not respawn: {@link DeathRouting#CORPSE} drops the implant, {@link DeathRouting#KEEP} loses it, and
 * {@link #keepInventory()} is {@code false}.
 */
public final class ImplantDeathEvent extends Event {
    private final LivingEntity holder;
    private final UUID instanceId;
    private final ResourceLocation implantId;
    private final boolean keepInventory;
    private DeathRouting routing;
    private final List<ItemStack> partialDrops = new ArrayList<>();

    /**
     * Creates the event.
     *
     * @param holder the dying holder
     * @param instanceId the instance
     * @param implantId the instance's implant
     * @param keepInventory whether the {@code keepInventory} game rule applies
     * @param routing the routing from the implant's {@code on_death}, its chance already rolled
     */
    public ImplantDeathEvent(LivingEntity holder, UUID instanceId, ResourceLocation implantId, boolean keepInventory,
            DeathRouting routing) {
        this.holder = Objects.requireNonNull(holder, "holder");
        this.instanceId = Objects.requireNonNull(instanceId, "instanceId");
        this.implantId = Objects.requireNonNull(implantId, "implantId");
        this.keepInventory = keepInventory;
        this.routing = Objects.requireNonNull(routing, "routing");
    }

    /**
     * Returns the dying holder: a player or a mob.
     *
     * @return the holder
     */
    public LivingEntity holder() {
        return holder;
    }

    /**
     * Returns the instance.
     *
     * @return the Instance ID
     */
    public UUID instanceId() {
        return instanceId;
    }

    /**
     * Returns the instance's implant.
     *
     * @return the implant ID
     */
    public ResourceLocation implantId() {
        return implantId;
    }

    /**
     * Returns whether the {@code keepInventory} game rule applies to this death. Which {@code on_death} routing an
     * implant takes can differ from it ({@code keep_implants} in {@code model/death.json}).
     *
     * @return {@code true} with {@code keepInventory}
     */
    public boolean keepInventory() {
        return keepInventory;
    }

    /**
     * Returns the routing that will apply. A {@code chance} in {@code on_death} is rolled before this event; after a
     * failed roll it is {@link DeathRouting#DESTROY}, which {@link #setRouting} can still change.
     *
     * @return the routing
     */
    public DeathRouting routing() {
        return routing;
    }

    /**
     * Changes the routing.
     *
     * @param routing the new routing
     */
    public void setRouting(DeathRouting routing) {
        this.routing = Objects.requireNonNull(routing, "routing");
    }

    /**
     * Adds an item that leaves the body with this death.
     *
     * @param stack the item; a copy is stored, empty stacks are ignored
     */
    public void addPartialDrop(ItemStack stack) {
        Objects.requireNonNull(stack, "stack");
        if (!stack.isEmpty()) {
            partialDrops.add(stack.copy());
        }
    }

    /**
     * Returns the partial drops added so far.
     *
     * @return an unmodifiable list
     */
    public List<ItemStack> partialDrops() {
        return Collections.unmodifiableList(partialDrops);
    }
}
