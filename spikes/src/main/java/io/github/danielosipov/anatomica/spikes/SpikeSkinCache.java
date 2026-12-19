package io.github.danielosipov.anatomica.spikes;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.yggdrasil.ProfileResult;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.PlayerSkin;

/**
 * Client-side asynchronous {@link GameProfile} texture fetcher for Spikes 3 and 5.
 *
 * <p>{@link net.minecraft.client.resources.SkinManager#getInsecureSkin(GameProfile)} only downloads
 * skins when the {@link GameProfile} carries signed {@code textures} properties. This cache fetches
 * the signed profile asynchronously via {@code MinecraftSessionService.fetchProfile(uuid, false)}
 * and falls back cleanly to {@code DefaultPlayerSkin} while loading or for offline UUIDs.
 */
public final class SpikeSkinCache {
    private static final Map<UUID, GameProfile> RESOLVED = new ConcurrentHashMap<>();
    private static final Set<UUID> IN_FLIGHT = ConcurrentHashMap.newKeySet();

    private SpikeSkinCache() {}

    public static PlayerSkin resolveSkin(UUID uuid, String fallbackName) {
        Minecraft mc = Minecraft.getInstance();
        GameProfile profile = RESOLVED.get(uuid);
        if (profile == null) {
            profile = new GameProfile(uuid, fallbackName);
            if (IN_FLIGHT.add(uuid)) {
                CompletableFuture.runAsync(() -> {
                    try {
                        ProfileResult result = mc.getMinecraftSessionService().fetchProfile(uuid, false);
                        RESOLVED.put(uuid, result != null
                                ? result.profile()
                                : new GameProfile(uuid, fallbackName));
                    } catch (RuntimeException ignored) {
                        RESOLVED.put(uuid, new GameProfile(uuid, fallbackName));
                    } finally {
                        IN_FLIGHT.remove(uuid);
                    }
                }, Util.nonCriticalIoPool());
            }
        }
        return mc.getSkinManager().getInsecureSkin(profile);
    }
}
