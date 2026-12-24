package io.github.danielosipov.anatomica.api.runtime;

import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.ApiStatus;

/**
 * Mutates runtime values that change without a procedure (Spec 17.1). Every method must be called on the logical
 * server, and changes sync to the holder's client. The holder is a player or a mob with a body; abilities, toggles and
 * hotkeys can only be changed on players.
 */
@ApiStatus.NonExtendable
public interface RuntimeService {
    /**
     * Temporarily disables an implant instance (for example an EMP hit): adds the inactive reason
     * {@link io.github.danielosipov.anatomica.api.body.InactiveReasons#DISABLED} for {@code ticks}. See
     * {@link #addInactiveReason}.
     *
     * @param holder the body holder
     * @param instanceId the installed instance
     * @param ticks duration in {@code world_time} ticks, {@code > 0}
     * @return {@code false} if a listener cancelled the disable
     * @throws IllegalArgumentException if the instance is not installed or {@code ticks <= 0}
     */
    boolean disable(LivingEntity holder, UUID instanceId, int ticks);

    /**
     * Ends a disable early: removes {@link io.github.danielosipov.anatomica.api.body.InactiveReasons#DISABLED}.
     *
     * @param holder the body holder
     * @param instanceId the installed instance
     * @return {@code true} if the instance was disabled
     */
    boolean enable(LivingEntity holder, UUID instanceId);

    /**
     * Adds an inactive reason to an implant instance (Spec 8.4). An inactive implant provides no functions, effects,
     * attributes or abilities, keeps its provided slots and its allocation, and stops pool drain, regeneration and max
     * bonuses. A timed reason never shortens an existing one, and an open reason stays open. Reasons are persisted
     * and clear on death. Fires {@link ImplantInactiveEvent.Start}; when the instance becomes inactive, its
     * {@code on_inactive} hooks run with the reason.
     *
     * @param holder the body holder
     * @param instanceId the installed instance
     * @param reason any reason except the library-managed
     *        {@link io.github.danielosipov.anatomica.api.body.InactiveReasons#isLibraryManaged ones}
     * @param ticks duration in {@code world_time} ticks, each value {@code > 0}; empty to last until removed
     * @return {@code false} if a listener cancelled it
     * @throws IllegalArgumentException if the instance is not installed, the reason is library-managed, or
     *         {@code ticks <= 0}
     */
    boolean addInactiveReason(LivingEntity holder, UUID instanceId, ResourceLocation reason, OptionalInt ticks);

    /**
     * Removes an inactive reason. Fires {@link ImplantInactiveEvent.End}; when no reason is left, the instance's
     * {@code on_active} hooks run with the removed reason.
     *
     * @param holder the body holder
     * @param instanceId the installed instance
     * @param reason the reason
     * @return {@code true} if the instance had the reason
     * @throws IllegalArgumentException if the reason is library-managed
     */
    boolean removeInactiveReason(LivingEntity holder, UUID instanceId, ResourceLocation reason);

    /**
     * Returns the state of a toggle ability (Spec 8.3).
     *
     * @param holder the body holder
     * @param instanceId the installed instance
     * @param abilityId the toggle ability
     * @return whether it is on; empty if the instance is not installed or the ability is not a toggle
     */
    Optional<Boolean> toggleState(LivingEntity holder, UUID instanceId, ResourceLocation abilityId);

    /**
     * Switches a toggle ability without costs, cooldown or checks (for mod mechanics; players switch through
     * {@link #activateAbility}). Fires {@link AbilityEvent.Toggled} when the state changes. At an empty pool a toggle
     * that drains it is switched off again at once. On a mob nothing changes and this returns {@code false}.
     *
     * @param holder the body holder
     * @param instanceId the installed instance
     * @param abilityId the toggle ability
     * @param on the new state
     * @return {@code true} if the state changed
     * @throws IllegalArgumentException if the instance is not installed or the ability is not one of its toggles
     */
    boolean setToggle(LivingEntity holder, UUID instanceId, ResourceLocation abilityId, boolean on);

    /**
     * Sets a pool resource, clamped to {@code [0, max]}. Upkeep reacts at once (Spec 6.2): implants may lose power or
     * start again before this returns.
     *
     * @param holder the body holder
     * @param resource the pool resource
     * @param value the new value
     * @return the stored value
     * @throws IllegalArgumentException if {@code resource} is unknown or an allocation, or {@code value} is not finite
     */
    double setResource(LivingEntity holder, ResourceLocation resource, double value);

    /**
     * Adds to a pool resource, clamped to {@code [0, max]}. A negative amount is also taken in Creative and Spectator;
     * use {@link #trySpend} for costs.
     *
     * @param holder the body holder
     * @param resource the pool resource
     * @param amount the amount to add (negative to remove)
     * @return the amount actually applied
     * @throws IllegalArgumentException if {@code resource} is unknown or an allocation, or {@code amount} is not finite
     */
    double addResource(LivingEntity holder, ResourceLocation resource, double amount);

    /**
     * Spends all costs atomically, or nothing if any pool is short. In Creative and Spectator costs are free and nothing
     * is spent (Spec 6.3).
     *
     * @param holder the body holder
     * @param costs amounts per pool resource
     * @return {@code true} if everything was spent
     * @throws IllegalArgumentException if a cost is negative or not finite
     */
    boolean trySpend(LivingEntity holder, Map<ResourceLocation, Double> costs);

    /**
     * Sets a maturation counter's elapsed ticks (for playtesting or mod mechanics). Stage events fire again once the
     * counter re-reaches a stage.
     *
     * @param holder the body holder
     * @param instanceId the installed instance
     * @param counter the counter ID
     * @param ticks the elapsed ticks, clamped to the counter's duration
     * @throws IllegalArgumentException if the instance or counter is unknown
     */
    void setMaturation(LivingEntity holder, UUID instanceId, String counter, long ticks);

    /**
     * Activates an ability after the library's checks (attached, no inactive reason, requirements, cooldown, resources)
     * and {@link AbilityEvent.Activate}, then runs its actions. A toggle ability switches instead (costs only when
     * switching on) and fires {@link AbilityEvent.Toggled}. Any other ability is let go of at once, see
     * {@link AbilityEvent.Released}.
     *
     * @param holder the body holder
     * @param instanceId the installed instance
     * @param abilityId the ability
     * @return the outcome
     */
    ActivationResult activateAbility(LivingEntity holder, UUID instanceId, ResourceLocation abilityId);

    /**
     * Assigns a hotkey to a keybind ability or a zoom of an implant, replacing its previous one, or clears it. An
     * ability has at most one hotkey; one hotkey may trigger several abilities. Hotkeys belong to the instance and stay
     * on its item when it is removed.
     *
     * @param holder the body holder
     * @param instanceId the installed instance
     * @param abilityId the ability or zoom
     * @param hotkey the hotkey, or empty to clear it
     * @return the outcome
     */
    BindResult setHotkey(LivingEntity holder, UUID instanceId, ResourceLocation abilityId, Optional<Hotkey> hotkey);
}
