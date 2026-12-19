package io.github.danielosipov.anatomica.core.deficit;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;

/**
 * Independent vital grace timers per lethal deficit rule (Spec 9.7). A timer holds the remaining ticks; it counts down
 * only while the holder is online and not suspended (Creative/Spectator), so logging out freezes it.
 */
public final class GraceTimers {
    private GraceTimers() {}

    /**
     * @param timers the remaining ticks after this tick
     * @param expired lethal rules whose timer is at 0: the holder must die now (retried every tick until it does)
     * @param changed whether a timer started or stopped, so the owner needs a sync; plain countdown steps do not
     */
    public record Tick(Map<AnatomicaId, Integer> timers, Set<AnatomicaId> expired, boolean changed) {
        public Tick {
            timers = Collections.unmodifiableMap(new LinkedHashMap<>(timers));
            expired = Set.copyOf(expired);
        }
    }

    /**
     * Advances {@code current} by one tick.
     *
     * @param lethal the active lethal rules with their own grace length (empty = {@code defaultGrace})
     */
    public static Tick tick(Map<AnatomicaId, Integer> current, Map<AnatomicaId, OptionalLong> lethal, long defaultGrace,
            boolean suspended) {
        Map<AnatomicaId, Integer> next = new LinkedHashMap<>();
        Set<AnatomicaId> expired = new LinkedHashSet<>();
        boolean changed = false;
        for (Map.Entry<AnatomicaId, OptionalLong> rule : lethal.entrySet()) {
            Integer remaining = current.get(rule.getKey());
            if (remaining == null) {
                next.put(rule.getKey(), full(rule.getValue(), defaultGrace));
                changed = true;
            } else if (suspended) {
                next.put(rule.getKey(), remaining);
            } else if (remaining > 0) {
                next.put(rule.getKey(), remaining - 1);
            } else {
                next.put(rule.getKey(), 0);
                expired.add(rule.getKey());
            }
        }
        if (!next.keySet().equals(current.keySet())) {
            changed = true;
        }
        return new Tick(next, expired, changed);
    }

    /** One client-side step between owner syncs: the server starts and stops timers and decides about expiry. */
    public static Map<AnatomicaId, Integer> countDown(Map<AnatomicaId, Integer> current) {
        Map<AnatomicaId, Integer> next = new LinkedHashMap<>(current);
        next.replaceAll((rule, remaining) -> Math.max(0, remaining - 1));
        return next;
    }

    /** Restarts every active lethal rule's timer at full length (after a Totem save, Spec 16.1). */
    public static Map<AnatomicaId, Integer> resetAll(Map<AnatomicaId, Integer> current,
            Map<AnatomicaId, OptionalLong> lethal, long defaultGrace) {
        Map<AnatomicaId, Integer> next = new LinkedHashMap<>(current);
        lethal.forEach((rule, grace) -> next.put(rule, full(grace, defaultGrace)));
        return next;
    }

    private static int full(OptionalLong grace, long defaultGrace) {
        return (int) Math.min(Integer.MAX_VALUE, grace.orElse(defaultGrace));
    }
}
