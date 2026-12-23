package io.github.danielosipov.anatomica.api.client;

import java.util.Objects;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * The keys that activate the local player's abilities (Spec 8.3): the hotkeys assigned in the radial menu and the keys
 * mods register with {@link RegisterAbilityKeysEvent}.
 */
public final class AbilityKeys {
    private static volatile BiPredicate<UUID, ResourceLocation> held;

    private AbilityKeys() {}

    /**
     * Returns whether a key that was pressed for an ability is still down. It says nothing about whether the ability
     * could be activated; the server decides that and fires
     * {@link io.github.danielosipov.anatomica.api.runtime.AbilityEvent.Released} there. A registered key counts for every
     * implant with the ability, because only the server knows which one it activated. Opening a screen lets go of all keys,
     * and using the radial menu holds none. Call it on the client thread.
     *
     * @param instanceId the installed instance
     * @param abilityId the ability
     * @return whether a key for the ability is held
     * @throws IllegalStateException if Anatomica's client is not loaded
     */
    public static boolean isHeld(UUID instanceId, ResourceLocation abilityId) {
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(abilityId, "abilityId");
        BiPredicate<UUID, ResourceLocation> current = held;
        if (current == null) {
            throw new IllegalStateException("Anatomica's client is not loaded");
        }
        return current.test(instanceId, abilityId);
    }

    /**
     * Registers Anatomica's key tracking; called once by Anatomica's client.
     *
     * @param heldKeys tells whether a key for an instance's ability is held
     */
    @ApiStatus.Internal
    public static void setTracker(BiPredicate<UUID, ResourceLocation> heldKeys) {
        held = Objects.requireNonNull(heldKeys, "heldKeys");
    }
}
