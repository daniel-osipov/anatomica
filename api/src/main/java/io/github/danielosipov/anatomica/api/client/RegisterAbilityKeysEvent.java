package io.github.danielosipov.anatomica.api.client;

import java.util.List;
import java.util.Objects;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.Event;
import net.neoforged.fml.event.IModBusEvent;
import org.jetbrains.annotations.ApiStatus;

/**
 * Fired once on the mod event bus during client setup, on the physical client only, so mods can give an ability a key of
 * their own that works without assigning a hotkey first. Players change it in the game's controls.
 *
 * <p>Register the {@link KeyMapping} itself with NeoForge's {@code RegisterKeyMappingsEvent} as usual. Anatomica then
 * reads the key, asks the server to activate the ability, and tells it when the key goes up.
 */
public final class RegisterAbilityKeysEvent extends Event implements IModBusEvent {
    private final List<Registration> keys;

    /**
     * A key and the ability it activates.
     *
     * @param key the key mapping
     * @param abilityId the ability
     */
    @ApiStatus.Internal
    public record Registration(KeyMapping key, ResourceLocation abilityId) {}

    /**
     * Creates the event. Only Anatomica fires it; registered keys are added to the given list.
     *
     * @param keys receives the registrations
     */
    @ApiStatus.Internal
    public RegisterAbilityKeysEvent(List<Registration> keys) {
        this.keys = Objects.requireNonNull(keys, "keys");
    }

    /**
     * Makes a key activate an ability. If the player has several implants with it, a press activates the first one that is
     * ready, in the order they were installed, so while one cools down the next one answers. The ability needs the input
     * {@code keybind}; it can still have hotkeys and is still in the radial menu.
     *
     * @param key a key mapping of the mod
     * @param abilityId the ability, which is the implant's namespace plus the effect key
     * @throws IllegalArgumentException if the key already activates this ability
     */
    public void register(KeyMapping key, ResourceLocation abilityId) {
        Registration registration = new Registration(Objects.requireNonNull(key, "key"),
                Objects.requireNonNull(abilityId, "abilityId"));
        if (keys.contains(registration)) {
            throw new IllegalArgumentException("Key '" + key.getName() + "' already activates '" + abilityId + "'");
        }
        keys.add(registration);
    }
}
