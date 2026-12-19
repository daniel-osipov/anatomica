package io.github.danielosipov.anatomica.core.runtime;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.effect.EffectAction;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.IntUnaryOperator;

/**
 * Inactive reasons of implant instances (Spec 8.4). The stored reasons are the single source of truth: an instance is
 * inactive while it has at least one, and the runtime ticker clears timed reasons once their end has passed.
 */
public final class InactiveMath {
    private InactiveMath() {}

    /** A timed reason of one instance that ends at {@code at}. */
    public record Expiry(UUID instanceId, AnatomicaId reason, long at) {
        public Expiry {
            Objects.requireNonNull(instanceId, "instanceId");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Disables {@code instanceId} until at least {@code now + ticks}; an existing longer disable is kept.
     *
     * @throws IllegalArgumentException if {@code ticks <= 0} or the instance is not installed
     */
    public static BodyState disable(BodyState state, UUID instanceId, long now, long ticks) {
        return addReason(state, instanceId, CoreIds.DISABLED_REASON, now, OptionalLong.of(ticks));
    }

    /**
     * Adds {@code reason} until {@code now + ticks}, or until removed when {@code ticks} is empty. An existing reason
     * is never shortened, and an open reason stays open.
     *
     * @throws IllegalArgumentException if {@code ticks <= 0} or the instance is not installed
     */
    public static BodyState addReason(BodyState state, UUID instanceId, AnatomicaId reason, long now,
            OptionalLong ticks) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(reason, "reason");
        if (ticks.isPresent() && ticks.getAsLong() <= 0) {
            throw new IllegalArgumentException("Inactive duration must be > 0 ticks, was " + ticks.getAsLong());
        }
        ImplantInstanceRecord inst = require(state, instanceId);
        Long existing = inst.inactiveReasons().get(reason);
        long until;
        if (ticks.isEmpty() || (existing != null && existing == 0L)) {
            until = 0L;
        } else {
            until = Math.max(1L, Math.addExact(now, ticks.getAsLong()));
            if (existing != null) {
                until = Math.max(existing, until);
            }
        }
        Map<AnatomicaId, Long> next = new LinkedHashMap<>(inst.inactiveReasons());
        next.put(reason, until);
        return state.withImplant(inst.withInactiveReasons(next));
    }

    /** Removes {@code reason}; returns {@code state} itself when the instance does not have it. */
    public static BodyState removeReason(BodyState state, UUID instanceId, AnatomicaId reason) {
        ImplantInstanceRecord inst = require(state, instanceId);
        if (!inst.inactiveReasons().containsKey(reason)) {
            return state;
        }
        Map<AnatomicaId, Long> next = new LinkedHashMap<>(inst.inactiveReasons());
        next.remove(reason);
        return state.withImplant(inst.withInactiveReasons(next));
    }

    /** Timed reasons that have ended at {@code now}, in installation order. */
    public static List<Expiry> expired(BodyState state, long now) {
        List<Expiry> out = new ArrayList<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            inst.inactiveReasons().forEach((reason, until) -> {
                if (until > 0L && until <= now) {
                    out.add(new Expiry(inst.instanceId(), reason, until));
                }
            });
        }
        return out;
    }

    /** Removes the given reasons; unknown instances and reasons are ignored. */
    public static BodyState clear(BodyState state, Collection<Expiry> expiries) {
        Map<UUID, ImplantInstanceRecord> next = new LinkedHashMap<>(state.implants());
        boolean changed = false;
        for (Expiry expiry : expiries) {
            ImplantInstanceRecord inst = next.get(expiry.instanceId());
            if (inst != null && inst.inactiveReasons().containsKey(expiry.reason())) {
                Map<AnatomicaId, Long> reasons = new LinkedHashMap<>(inst.inactiveReasons());
                reasons.remove(expiry.reason());
                next.put(inst.instanceId(), inst.withInactiveReasons(reasons));
                changed = true;
            }
        }
        return changed ? state.withImplants(next) : state;
    }

    /** Every instance without inactive reasons, as after a death (Spec 8.4); toggle states are kept. */
    public static BodyState clearAll(BodyState state) {
        Map<UUID, ImplantInstanceRecord> next = new LinkedHashMap<>(state.implants());
        boolean changed = false;
        for (ImplantInstanceRecord inst : state.implants().values()) {
            if (inst.inactive()) {
                next.put(inst.instanceId(), inst.withInactiveReasons(Map.of()));
                changed = true;
            }
        }
        return changed ? state.withImplants(next) : state;
    }

    /**
     * The attached instances a {@code disable} action hits. {@code self} is the instance that owns the triggering hook
     * or ability (empty for overflow tiers, which then hit nothing with {@code target: self}). A random pick chooses
     * among matching instances that are not disabled yet, via {@code randomIndex(bound)}.
     */
    public static List<UUID> targets(AnatomicaDataPack pack, EvaluatedBody evaluated, BodyState state,
            Optional<UUID> self, EffectAction.Disable action, IntUnaryOperator randomIndex) {
        List<UUID> matching = new ArrayList<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            if (!evaluated.activeInstanceIds().contains(inst.instanceId())) {
                continue;
            }
            boolean match = switch (action.target()) {
                case SELF -> self.isPresent() && self.get().equals(inst.instanceId());
                case IMPLANT -> action.id().isPresent() && action.id().get().equals(inst.implantId());
                case TAG -> action.id().isPresent() && pack.tagsOf(inst).contains(action.id().get());
            };
            if (match) {
                matching.add(inst.instanceId());
            }
        }
        if (!action.random()) {
            return List.copyOf(matching);
        }
        List<UUID> enabled = matching.stream().filter(id -> !state.implants().get(id).disabled()).toList();
        if (enabled.isEmpty()) {
            return List.of();
        }
        return List.of(enabled.get(Math.floorMod(randomIndex.applyAsInt(enabled.size()), enabled.size())));
    }

    private static ImplantInstanceRecord require(BodyState state, UUID instanceId) {
        ImplantInstanceRecord inst = state.implants().get(Objects.requireNonNull(instanceId, "instanceId"));
        if (inst == null) {
            throw new IllegalArgumentException("Implant instance '" + instanceId + "' is not installed");
        }
        return inst;
    }
}
