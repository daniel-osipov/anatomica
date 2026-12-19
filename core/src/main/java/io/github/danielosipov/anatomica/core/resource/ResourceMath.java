package io.github.danielosipov.anatomica.core.resource;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import io.github.danielosipov.anatomica.core.time.ClockKind;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure resource math (Spec 6). Pools are resolved lazily from their last checkpoint at the current rates, so every
 * change of rates (install, remove, disable, enable) must checkpoint first; {@link #checkpoint} does exactly that.
 */
public final class ResourceMath {
    /** Amounts and rates this close to 0 are rounding noise from summing rates, not energy. */
    static final double NOISE = 1.0e-9;

    private ResourceMath() {}

    /** Whether a pool with this net rate is running down. */
    public static boolean losing(double netRatePerTick) {
        return netRatePerTick < -NOISE;
    }

    /** Allocation status; {@code tier} is the highest overflow tier reached. */
    public record AllocationStatus(double used, double max, Optional<String> tier) {}

    /** Pool status at a point in time. */
    public record PoolStatus(double current, double max, double netRatePerTick) {}

    /** A new body state plus pools that just crossed into depletion while their net rate is negative. */
    public record Mutation(BodyState state, List<AnatomicaId> depleted) {
        public Mutation {
            Objects.requireNonNull(state, "state");
            depleted = List.copyOf(depleted);
        }
    }

    public static AllocationStatus allocation(ResourceDefinition.Allocation def, ResourceContext ctx) {
        double[] used = {0.0};
        double[] max = {def.baseMax() + ctx.attributeMax(def)};
        ctx.forEachUse(def.id(), (inst, use) -> {
            used[0] += use.cost();
            if (!inst.inactive()) {
                max[0] += use.maxBonus();
            }
        });
        max[0] = Math.max(0.0, max[0]);
        Optional<String> tier = Optional.empty();
        for (ResourceDefinition.OverflowTier t : def.tiers()) {
            if (used[0] - max[0] > t.above()) {
                tier = Optional.of(t.id());
            }
        }
        return new AllocationStatus(used[0], max[0], tier);
    }

    public static double poolMax(ResourceDefinition.Pool def, ResourceContext ctx) {
        double[] max = {def.baseMax() + ctx.attributeMax(def)};
        ctx.forEachUse(def.id(), (inst, use) -> {
            if (!inst.inactive()) {
                max[0] += use.maxBonus();
            }
        });
        return Math.max(0.0, max[0]);
    }

    /** Regeneration minus passive drain, toggle drain and upkeep; only regeneration while power is free (Spec 6.3). */
    public static double netRate(ResourceDefinition.Pool def, ResourceContext ctx) {
        double[] rate = {ctx.freePower() ? Math.max(0.0, def.baseRegenPerTick()) : def.baseRegenPerTick()};
        ctx.forEachUse(def.id(), (inst, use) -> {
            if (!inst.inactive()) {
                rate[0] += use.regenPerTick() - (ctx.freePower() ? 0.0 : use.drainPerTick());
            }
        });
        if (!ctx.freePower()) {
            ctx.forEachToggleDrain(def.id(), drain -> rate[0] -= drain);
            ctx.forEachUpkeep(def.id(), (inst, upkeep) -> rate[0] -= upkeep.perTick());
        }
        return rate[0];
    }

    /** The pool's value at {@code now}, without mutating anything. */
    public static PoolStatus pool(ResourceDefinition.Pool def, ResourceContext ctx, long now) {
        double max = poolMax(def, ctx);
        double net = netRate(def, ctx);
        PoolResourceRecord record = ctx.state().resources().get(def.id());
        if (record == null) {
            return new PoolStatus(clamp(def.initial().orElse(max), max), max, net);
        }
        // The max only changes at checkpoints, so a stored value above it was clamped from the checkpoint on.
        return advance(new PoolStatus(clamp(record.current(), max), max, net),
                ClockKind.elapsed(record.lastUpdatedWorldTime(), now));
    }

    /**
     * {@code status} after {@code elapsedTicks} more ticks at its net rate, clamped to {@code [0, max]}. Pools are
     * linear between body changes, so a client advances the server's snapshot with this (Spec 13.1).
     */
    public static PoolStatus advance(PoolStatus status, long elapsedTicks) {
        double current = clamp(status.current() + status.netRatePerTick() * Math.max(0L, elapsedTicks), status.max());
        if (current < NOISE && losing(status.netRatePerTick())) {
            current = 0.0;
        }
        return new PoolStatus(current, status.max(), status.netRatePerTick());
    }

    /**
     * Writes every pool's current value as a checkpoint at {@code now}. Pools a body has never used and whose max is
     * 0 are not materialized.
     */
    public static Mutation checkpoint(ResourceContext ctx, long now) {
        Map<AnatomicaId, PoolResourceRecord> next = new LinkedHashMap<>(ctx.state().resources());
        List<AnatomicaId> depleted = new ArrayList<>();
        boolean changed = false;
        for (ResourceDefinition def : ctx.pack().resources().values()) {
            if (!(def instanceof ResourceDefinition.Pool pool)) {
                continue;
            }
            PoolResourceRecord before = next.get(pool.id());
            PoolStatus status = pool(pool, ctx, now);
            if (before == null && status.max() <= 0.0) {
                continue;
            }
            PoolResourceRecord after = new PoolResourceRecord(status.current(), now, ctx.attributeMax(pool));
            if (!after.equals(before)) {
                next.put(pool.id(), after);
                changed = true;
            }
            double previous = before == null ? clamp(pool.initial().orElse(status.max()), status.max()) : before.current();
            if (previous > 0.0 && status.current() <= 0.0 && losing(status.netRatePerTick())) {
                depleted.add(pool.id());
            }
        }
        return new Mutation(changed ? ctx.state().withResources(next) : ctx.state(), depleted);
    }

    /**
     * Spends all {@code costs} atomically, or returns empty if any pool is unknown or short. Costs nothing while power
     * is free (Spec 6.3).
     *
     * @throws IllegalArgumentException if a cost is negative or not finite
     */
    public static Optional<Mutation> trySpend(ResourceContext ctx, Map<AnatomicaId, Double> costs, long now) {
        for (Map.Entry<AnatomicaId, Double> cost : costs.entrySet()) {
            double value = cost.getValue();
            if (!Double.isFinite(value) || value < 0.0) {
                throw new IllegalArgumentException("Cost for '" + cost.getKey() + "' must be finite and >= 0, was " + value);
            }
        }
        Mutation base = checkpoint(ctx, now);
        Map<AnatomicaId, PoolResourceRecord> next = new LinkedHashMap<>(base.state().resources());
        ResourceContext checkpointed = ctx.withState(base.state());
        List<AnatomicaId> depleted = new ArrayList<>(base.depleted());
        for (Map.Entry<AnatomicaId, Double> cost : costs.entrySet()) {
            if (!(ctx.pack().resources().get(cost.getKey()) instanceof ResourceDefinition.Pool pool)) {
                return Optional.empty();
            }
            double current = pool(pool, checkpointed, now).current();
            double amount = ctx.freePower() ? 0.0 : cost.getValue();
            if (current < amount) {
                return Optional.empty();
            }
            double after = current - amount;
            next.put(pool.id(), new PoolResourceRecord(after, now, checkpointed.attributeMax(pool)));
            if (after <= 0.0 && losing(netRate(pool, checkpointed))) {
                depleted.add(pool.id());
            }
        }
        return Optional.of(new Mutation(base.state().withResources(next), depleted));
    }

    /** Adds {@code amount} (may be negative) to a pool, clamped to {@code [0, max]}. */
    public static Mutation add(ResourceContext ctx, AnatomicaId resource, double amount, long now) {
        ResourceDefinition.Pool pool = requirePool(ctx.pack().resources(), resource);
        Mutation base = checkpoint(ctx, now);
        PoolStatus status = pool(pool, ctx.withState(base.state()), now);
        return setValue(base, pool, ctx, status, status.current() + amount, now);
    }

    /** Sets a pool to {@code value}, clamped to {@code [0, max]}. */
    public static Mutation set(ResourceContext ctx, AnatomicaId resource, double value, long now) {
        ResourceDefinition.Pool pool = requirePool(ctx.pack().resources(), resource);
        Mutation base = checkpoint(ctx, now);
        return setValue(base, pool, ctx, pool(pool, ctx.withState(base.state()), now), value, now);
    }

    private static Mutation setValue(Mutation base, ResourceDefinition.Pool pool, ResourceContext ctx, PoolStatus status,
            double value, long now) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("Resource value must be finite");
        }
        double after = clamp(value, status.max());
        Map<AnatomicaId, PoolResourceRecord> next = new LinkedHashMap<>(base.state().resources());
        next.put(pool.id(), new PoolResourceRecord(after, now, ctx.withState(base.state()).attributeMax(pool)));
        List<AnatomicaId> depleted = new ArrayList<>(base.depleted());
        if (status.current() > 0.0 && after <= 0.0 && losing(status.netRatePerTick())) {
            depleted.add(pool.id());
        }
        return new Mutation(base.state().withResources(next), depleted);
    }

    /**
     * @throws IllegalArgumentException if {@code resource} is not a defined pool
     */
    public static ResourceDefinition.Pool requirePool(Map<AnatomicaId, ResourceDefinition> defs, AnatomicaId resource) {
        ResourceDefinition def = defs.get(resource);
        if (def instanceof ResourceDefinition.Pool pool) {
            return pool;
        }
        throw new IllegalArgumentException(def == null
                ? "Unknown resource '" + resource + "'"
                : "Resource '" + resource + "' is an allocation; its value is derived from installed implants");
    }

    private static double clamp(double value, double max) {
        return Math.max(0.0, Math.min(max, value));
    }
}
