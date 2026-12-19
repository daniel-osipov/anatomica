package io.github.danielosipov.anatomica.core.resource;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.ModelSections;
import io.github.danielosipov.anatomica.core.data.PowerConfig;
import io.github.danielosipov.anatomica.core.implant.Upkeep;
import io.github.danielosipov.anatomica.core.runtime.InactiveMath;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Resolves pools, timed inactive reasons and power upkeep up to a point in time (Spec 6, 6.2). Between two power events
 * every rate is constant, so a body is solved piecewise: a reason ends, a pool runs empty, or a pool reaches the
 * restart threshold of an unpowered implant. At an empty pool draining toggles switch off first, then implants lose
 * power, lowest priority first.
 *
 * <p>Which instances are attached does not depend on inactive reasons or toggles, so one body evaluation is enough.
 */
public final class PowerMath {
    private static final Comparator<Powered> SHED_ORDER =
            Comparator.comparingInt((Powered p) -> p.upkeep().priority()).thenComparing(Powered::instanceId);
    private static final Comparator<Powered> START_ORDER =
            Comparator.comparingInt((Powered p) -> -p.upkeep().priority()).thenComparing(Powered::instanceId);

    private PowerMath() {}

    /** An attached instance and the pool its upkeep draws from. */
    private record Powered(UUID instanceId, Upkeep upkeep, ResourceDefinition.Pool pool) {}

    /** An instance that lost power ({@code powered == false}) or got it back. */
    public record Change(UUID instanceId, boolean powered) {}

    /**
     * @param state the body at the requested time; the same instance if nothing happened since its checkpoint
     * @param expired timed inactive reasons that ended
     * @param depleted pools that ran empty while losing, each once
     * @param switchedOff draining toggles switched off at an empty pool (Spec 8.3)
     * @param nextEvent {@code world_time} of the next change, or {@link Long#MAX_VALUE}
     */
    public record Result(BodyState state, List<InactiveMath.Expiry> expired, List<AnatomicaId> depleted,
            List<Toggles.Switched> switchedOff, long nextEvent) {
        public Result {
            expired = List.copyOf(expired);
            depleted = List.copyOf(depleted);
            switchedOff = List.copyOf(switchedOff);
        }
    }

    /** Resolves {@code state} from its last checkpoint up to {@code now}. */
    public static Result settle(AnatomicaDataPack pack, UUID ownerId, BodyState state, ResourceEnvironment environment,
            long now) {
        return new Solver(ResourceContext.of(pack, ownerId, state, environment), now).solve();
    }

    /** Instances in both bodies whose {@code unpowered} reason differs, in installation order. */
    public static List<Change> changes(BodyState before, BodyState after) {
        List<Change> out = new ArrayList<>();
        for (ImplantInstanceRecord inst : after.implants().values()) {
            ImplantInstanceRecord was = before.implants().get(inst.instanceId());
            if (was != null && unpowered(was) != unpowered(inst)) {
                out.add(new Change(inst.instanceId(), !unpowered(inst)));
            }
        }
        return out;
    }

    private static boolean unpowered(ImplantInstanceRecord inst) {
        return inst.inactiveReasons().containsKey(CoreIds.UNPOWERED_REASON);
    }

    private static final class Solver {
        private final AnatomicaDataPack pack;
        private final PowerConfig config;
        private final List<ResourceDefinition.Pool> pools;
        private final BodyState initial;
        private final long now;
        private final List<InactiveMath.Expiry> expired = new ArrayList<>();
        private final Set<AnatomicaId> depleted = new LinkedHashSet<>();
        private final List<Toggles.Switched> switchedOff = new ArrayList<>();
        private final Map<Cycle, Long> seen = new HashMap<>();
        private ResourceContext ctx;
        private long time;
        private boolean changed;

        Solver(ResourceContext ctx, long now) {
            this.pack = ctx.pack();
            this.config = pack.model(ModelSections.POWER);
            this.pools = pack.resources().values().stream().filter(ResourceDefinition.Pool.class::isInstance)
                    .map(ResourceDefinition.Pool.class::cast).toList();
            this.ctx = ctx;
            this.initial = ctx.state();
            this.now = now;
        }

        Result solve() {
            // Never start before a pool's own anchor: that would integrate the same span twice.
            time = Math.min(now, initial.resources().values().stream()
                    .mapToLong(PoolResourceRecord::lastUpdatedWorldTime).max().orElse(now));
            changed = pools.stream().anyMatch(this::startsMoving);
            checkpoint(time);
            applyRules();
            int steps = 0;
            for (long next = nextEvent(); next <= now && steps < config.maxCatchUpSteps(); next = nextEvent()) {
                steps++;
                changed = true;
                time = next;
                checkpoint(next);
                applyRules();
                skipCycles();
            }
            time = now;
            checkpoint(now);
            applyRules();
            adoptAttributes();
            return new Result(changed ? ctx.state() : initial, expired, List.copyOf(depleted), switchedOff, nextEvent());
        }

        /** A pool without a record stands still until it is written, so one with a rate needs its first checkpoint. */
        private boolean startsMoving(ResourceDefinition.Pool pool) {
            if (ctx.state().resources().containsKey(pool.id())) {
                return false;
            }
            ResourceMath.PoolStatus status = ResourceMath.pool(pool, ctx, now);
            return status.max() > 0.0 && (ResourceMath.losing(status.netRatePerTick())
                    || (status.netRatePerTick() > ResourceMath.NOISE && status.current() < status.max()));
        }

        private void checkpoint(long at) {
            ResourceMath.Mutation mutation = ResourceMath.checkpoint(ctx, at);
            ctx = ctx.withState(mutation.state());
            changed |= depleted.addAll(mutation.depleted());
        }

        private ResourceMath.PoolStatus status(ResourceDefinition.Pool pool) {
            return ResourceMath.pool(pool, ctx, time);
        }

        private void applyRules() {
            List<InactiveMath.Expiry> ended = InactiveMath.expired(ctx.state(), time);
            if (!ended.isEmpty()) {
                expired.addAll(ended);
                update(InactiveMath.clear(ctx.state(), ended));
            }
            clearStale();
            boolean progress = !ctx.freePower();
            while (progress) {
                progress = false;
                for (ResourceDefinition.Pool pool : pools) {
                    progress |= starve(pool);
                }
                progress = progress || start();
            }
        }

        private void update(BodyState next) {
            ctx = ctx.withState(next);
            changed = true;
            seen.clear();
        }

        /** Power is free, or the implant no longer draws upkeep from a pool. */
        private void clearStale() {
            for (ImplantInstanceRecord inst : ctx.state().implants().values()) {
                if (unpowered(inst) && (ctx.freePower() || ctx.upkeep(inst).flatMap(this::pool).isEmpty())) {
                    update(InactiveMath.removeReason(ctx.state(), inst.instanceId(), CoreIds.UNPOWERED_REASON));
                }
            }
        }

        private Optional<ResourceDefinition.Pool> pool(Upkeep upkeep) {
            return pack.resources().get(upkeep.resource()) instanceof ResourceDefinition.Pool pool ? Optional.of(pool)
                    : Optional.empty();
        }

        /** At an empty, losing pool: draining toggles off, then power off until the rest is covered. */
        private boolean starve(ResourceDefinition.Pool pool) {
            if (status(pool).current() > 0.0 || !ResourceMath.losing(status(pool).netRatePerTick())) {
                return false;
            }
            boolean progress = false;
            Toggles.SwitchOff off = Toggles.switchOffDraining(pack, ctx.state(), pool.id());
            if (!off.switched().isEmpty()) {
                switchedOff.addAll(off.switched());
                update(off.state());
                progress = true;
            }
            while (ResourceMath.losing(ResourceMath.netRate(pool, ctx))) {
                Optional<Powered> victim = upkeeps(inst -> !inst.inactive())
                        .filter(p -> p.pool().id().equals(pool.id()) && isLoad(p)).min(SHED_ORDER);
                if (victim.isEmpty()) {
                    break;
                }
                setUnpowered(victim.get().instanceId(), true);
                progress = true;
            }
            return progress;
        }

        /** Whether {@code p}'s pool is better off without it: a generator that gives more than it takes stays on. */
        private boolean isLoad(Powered p) {
            double own = ctx.use(ctx.state().implants().get(p.instanceId()), p.pool().id())
                    .map(use -> use.regenPerTick() - use.drainPerTick()).orElse(0.0);
            return ResourceMath.losing(own - p.upkeep().perTick());
        }

        /** Starts every unpowered implant whose pool reached its threshold, highest priority first. */
        private boolean start() {
            boolean progress = false;
            for (Powered p : upkeeps(PowerMath::unpowered).sorted(START_ORDER).toList()) {
                ResourceMath.PoolStatus status = status(p.pool());
                if (status.current() > 0.0 && status.current() >= threshold(p.upkeep(), status) - ResourceMath.NOISE) {
                    setUnpowered(p.instanceId(), false);
                    progress = true;
                }
            }
            return progress;
        }

        private double threshold(Upkeep upkeep, ResourceMath.PoolStatus status) {
            return upkeep.restartAbove().orElse(config.defaultRestartAbove()) * status.max();
        }

        private void setUnpowered(UUID instanceId, boolean unpowered) {
            BodyState next = unpowered
                    ? InactiveMath.addReason(ctx.state(), instanceId, CoreIds.UNPOWERED_REASON, time, OptionalLong.empty())
                    : InactiveMath.removeReason(ctx.state(), instanceId, CoreIds.UNPOWERED_REASON);
            ctx = ctx.withState(next);
            changed = true;
            // Losing a max bonus spills what no longer fits, even if another implant raises the max in this instant.
            checkpoint(time);
        }

        /** The matching attached instances that have upkeep. */
        private Stream<Powered> upkeeps(Predicate<ImplantInstanceRecord> filter) {
            return ctx.state().implants().values().stream().filter(filter).flatMap(inst -> ctx.upkeep(inst)
                    .flatMap(u -> pool(u).map(pool -> new Powered(inst.instanceId(), u, pool))).stream());
        }

        private long nextEvent() {
            long next = nextExpiry();
            for (ResourceDefinition.Pool pool : pools) {
                ResourceMath.PoolStatus status = status(pool);
                if (status.current() > 0.0 && ResourceMath.losing(status.netRatePerTick())) {
                    next = Math.min(next, after(status.current(), -status.netRatePerTick()));
                }
            }
            for (Powered p : upkeeps(PowerMath::unpowered).toList()) {
                ResourceMath.PoolStatus status = status(p.pool());
                if (status.max() > 0.0 && status.netRatePerTick() > ResourceMath.NOISE) {
                    next = Math.min(next, after(threshold(p.upkeep(), status) - status.current(), status.netRatePerTick()));
                }
            }
            return next;
        }

        private long nextExpiry() {
            return ctx.state().implants().values().stream().flatMap(i -> i.inactiveReasons().values().stream())
                    .filter(until -> until > 0L).mapToLong(Long::longValue).min().orElse(Long.MAX_VALUE);
        }

        /** The first whole tick at which {@code rate} has covered {@code distance}. */
        private long after(double distance, double rate) {
            double ticks = Math.max(1.0, Math.ceil(distance / rate - ResourceMath.NOISE));
            return ticks >= Long.MAX_VALUE - Math.max(0L, time) ? Long.MAX_VALUE : time + (long) ticks;
        }

        /** Pool values and who is unpowered; with equal rates ahead, an equal situation repeats. */
        private record Cycle(List<Double> values, Set<UUID> unpowered) {}

        /**
         * A body that always runs empty and recharges alternates for as long as its holder is away. Once a situation
         * repeats, whole cycles up to the next reason's end are skipped.
         */
        private void skipCycles() {
            Set<UUID> unpowered = new HashSet<>();
            ctx.state().implants().values().stream().filter(PowerMath::unpowered).forEach(i -> unpowered.add(i.instanceId()));
            Long before = seen.put(new Cycle(pools.stream().map(p -> status(p).current()).toList(), unpowered), time);
            if (before == null) {
                return;
            }
            long period = time - before;
            long cycles = (Math.min(now, nextExpiry() - 1L) - time) / period;
            if (cycles <= 0L) {
                return;
            }
            time += cycles * period;
            Map<AnatomicaId, PoolResourceRecord> moved = new LinkedHashMap<>(ctx.state().resources());
            for (ResourceDefinition.Pool pool : pools) {
                moved.computeIfPresent(pool.id(), (id, r) -> new PoolResourceRecord(r.current(), time, r.attributeMax()));
            }
            ctx = ctx.withState(ctx.state().withResources(moved));
            seen.clear();
        }

        /** Stores the current {@code max_attribute} values; the span before ran at the stored ones. */
        private void adoptAttributes() {
            if (!ctx.environment().adoptAttributes()) {
                return;
            }
            Map<AnatomicaId, PoolResourceRecord> next = new LinkedHashMap<>(ctx.state().resources());
            for (ResourceDefinition.Pool pool : pools) {
                double value = pool.maxAttribute().map(ctx.environment()::attribute).orElse(0.0);
                next.computeIfPresent(pool.id(), (id, r) -> new PoolResourceRecord(r.current(), r.lastUpdatedWorldTime(), value));
            }
            if (!next.equals(ctx.state().resources())) {
                update(ctx.state().withResources(next));
                checkpoint(now);
                applyRules();
            }
        }
    }
}
