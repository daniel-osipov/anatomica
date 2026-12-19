package io.github.danielosipov.anatomica.internal.client;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.yggdrasil.ProfileResult;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.PlayerSkin;

/**
 * Resolves the skins of players who may be offline, such as corpse owners (Spike 5). A plain {@link GameProfile}
 * has no signed textures, so the profile is fetched once in the background; the default skin shows until then and for
 * offline UUIDs. Item origins can carry any UUID, so both the cache and the concurrent lookups are bounded.
 */
public final class SkinCache {
    private static final int MAX_ENTRIES = 256;
    private static final int MAX_IN_FLIGHT = 8;
    private static final Map<UUID, GameProfile> RESOLVED = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, GameProfile> eldest) {
                    return size() > MAX_ENTRIES;
                }
            });
    private static final Set<UUID> IN_FLIGHT = ConcurrentHashMap.newKeySet();

    private SkinCache() {}

    public static PlayerSkin skin(UUID uuid, String name) {
        Minecraft mc = Minecraft.getInstance();
        GameProfile profile = RESOLVED.get(uuid);
        if (profile == null) {
            profile = new GameProfile(uuid, name);
            if (IN_FLIGHT.size() < MAX_IN_FLIGHT && IN_FLIGHT.add(uuid)) {
                CompletableFuture.runAsync(() -> {
                    try {
                        ProfileResult result = mc.getMinecraftSessionService().fetchProfile(uuid, false);
                        RESOLVED.put(uuid, result != null ? result.profile() : new GameProfile(uuid, name));
                    } catch (RuntimeException ex) {
                        RESOLVED.put(uuid, new GameProfile(uuid, name));
                    } finally {
                        IN_FLIGHT.remove(uuid);
                    }
                }, Util.nonCriticalIoPool());
            }
        }
        return mc.getSkinManager().getInsecureSkin(profile);
    }

    public static void clear() {
        RESOLVED.clear();
    }
}
