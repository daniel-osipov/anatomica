package io.github.danielosipov.anatomica.internal.client.ability;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.danielosipov.anatomica.api.client.RegisterAbilityKeysEvent;
import io.github.danielosipov.anatomica.internal.network.AbilityPayloads;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** The keys held down for an ability, and the keys mods registered for theirs (Spec 8.3). */
public final class HeldKeys {
    /** @param instanceId empty for a mod's key: the server picks the instance */
    private record Press(InputConstants.Key key, ResourceLocation abilityId, Optional<UUID> instanceId) {}

    private static final List<Press> PRESSED = new ArrayList<>();

    private static volatile List<RegisterAbilityKeysEvent.Registration> registered = List.of();

    private HeldKeys() {}

    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            List<RegisterAbilityKeysEvent.Registration> keys = new ArrayList<>();
            ModLoader.postEventWrapContainerInModOrder(new RegisterAbilityKeysEvent(keys));
            registered = List.copyOf(keys);
        });
    }

    public static boolean isHeld(UUID instanceId, ResourceLocation abilityId) {
        return PRESSED.stream().anyMatch(press -> press.abilityId().equals(abilityId)
                && press.instanceId().map(instanceId::equals).orElse(true));
    }

    /** Activates every ability a mod registered {@code key} for. The key mapping still sees the press. */
    static void pressRegistered(InputConstants.Key key) {
        for (RegisterAbilityKeysEvent.Registration registration : registered) {
            if (registration.key().isActiveAndMatches(key)) {
                press(new Press(key, registration.abilityId(), Optional.empty()));
                ClientAbilities.send(new AbilityPayloads.ActivateKey(registration.abilityId()));
            }
        }
    }

    static void pressHotkey(InputConstants.Key key, UUID instanceId, ResourceLocation abilityId) {
        press(new Press(key, abilityId, Optional.of(instanceId)));
        ClientAbilities.send(new AbilityPayloads.Activate(instanceId, abilityId, true));
    }

    private static void press(Press press) {
        PRESSED.remove(press);
        PRESSED.add(press);
    }

    static void released(InputConstants.Key key) {
        releaseIf(press -> press.key().equals(key));
    }

    /** Lets go of keys whose release the game never saw, and of all keys once the player cannot use them. */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        boolean usable = mc.player != null && mc.screen == null && mc.player.isAlive() && !mc.player.isSpectator();
        releaseIf(press -> !usable || !ClientKeys.isDown(press.key()));
    }

    public static void reset() {
        PRESSED.clear();
    }

    private static void releaseIf(Predicate<Press> released) {
        List<Press> gone = PRESSED.stream().filter(released).toList();
        PRESSED.removeAll(gone);
        gone.forEach(press -> ClientAbilities.send(new AbilityPayloads.Release(press.abilityId(), press.instanceId())));
    }
}
