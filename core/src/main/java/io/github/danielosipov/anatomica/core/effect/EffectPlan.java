package io.github.danielosipov.anatomica.core.effect;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.deficit.DeficitDefinition;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceContext;
import io.github.danielosipov.anatomica.core.resource.ResourceDefinition;
import io.github.danielosipov.anatomica.core.resource.ResourceMath;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The continuous effects and hooks a body should have right now (Spec 8.1): effective implants' blocks, the
 * active overflow tier of each allocation, and the generic blocks of active deficit rules (Spec 9.1). Always
 * recomputed from state, so nothing lingers after uninstall.
 *
 * <p>Spec 8.2 (M7): continuous blocks whose {@link Requirements} fail are left out; hooks keep theirs for a check when
 * they fire. Blocks a toggle switched off are left out. Level-based values resolve at the number of effective copies
 * of the implant; with {@code "stacking": "scaled"} only the first effective copy contributes. Lifecycle hooks run
 * from the definition and are not part of a plan.
 */
public final class EffectPlan {
    /**
     * Where a hook comes from: an implant instance, or an overflow tier or deficit rule ({@code instanceId} empty).
     *
     * @param source the implant ID or {@code <resource>#<tier>}, for logs
     * @param requirements checked when the hook fires
     * @param level the level for level-based values (copies of the implant; 1 otherwise)
     */
    public record HookSource(Optional<UUID> instanceId, Optional<AnatomicaId> implantId, String source, String key,
            EffectBlock.Hook hook, Requirements requirements, int level) {
        public HookSource {
            Objects.requireNonNull(instanceId, "instanceId");
            Objects.requireNonNull(implantId, "implantId");
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(hook, "hook");
            Objects.requireNonNull(requirements, "requirements");
        }
    }

    /** An attribute modifier with its level-based amount resolved. */
    public record Modifier(AnatomicaId attribute, double amount, EffectBlock.Operation operation) {
        public Modifier {
            Objects.requireNonNull(attribute, "attribute");
            Objects.requireNonNull(operation, "operation");
        }
    }

    /** A continuous mob effect with its level-based amplifier resolved to {@code [0, 255]}. */
    public record MobEffect(AnatomicaId effect, int amplifier, boolean ambient, boolean showParticles) {
        public MobEffect {
            Objects.requireNonNull(effect, "effect");
        }
    }

    private static final int MAX_AMPLIFIER = 255;

    private final Map<String, Modifier> attributeModifiers;
    private final Map<AnatomicaId, MobEffect> mobEffects;
    private final List<String> immunities;
    private final List<EffectBlock.Conceal> conceals;
    private final Map<EffectBlock.HookKind, List<HookSource>> hooks;

    private EffectPlan(Map<String, Modifier> attributeModifiers, Map<AnatomicaId, MobEffect> mobEffects,
            List<String> immunities, List<EffectBlock.Conceal> conceals, Map<EffectBlock.HookKind, List<HookSource>> hooks) {
        this.attributeModifiers = Collections.unmodifiableMap(attributeModifiers);
        this.mobEffects = Collections.unmodifiableMap(mobEffects);
        this.immunities = List.copyOf(immunities);
        this.conceals = List.copyOf(conceals);
        this.hooks = hooks;
    }

    /** The plan with deficit effects applied (not suspended), without clocks and with every predicate holding. */
    public static EffectPlan of(AnatomicaDataPack pack, UUID ownerId, BodyState state) {
        return of(pack, ownerId, state, false);
    }

    /**
     * @param deficitsSuspended whether deficit penalties are suspended (Creative/Spectator, Spec 9.7)
     */
    public static EffectPlan of(AnatomicaDataPack pack, UUID ownerId, BodyState state, boolean deficitsSuspended) {
        return of(pack, ownerId, state, deficitsSuspended, Requirements.Environment.NONE);
    }

    /**
     * @param env clocks and predicate tester for the {@code requirements} of continuous blocks
     */
    public static EffectPlan of(AnatomicaDataPack pack, UUID ownerId, BodyState state, boolean deficitsSuspended,
            Requirements.Environment env) {
        Objects.requireNonNull(env, "env");
        EvaluatedBody evaluated = BodyEvaluator.evaluate(state, pack, ownerId);
        Collector out = new Collector(pack, state, evaluated, env);

        Set<CopyGroup> scaledSeen = new HashSet<>();
        for (ImplantInstanceRecord inst : state.implants().values()) {
            Optional<ImplantDefinition> def = pack.implant(inst);
            if (def.isEmpty() || !evaluated.isEffective(inst.instanceId())) {
                continue;
            }
            EffectSet set = def.get().effectSet();
            if (set.stacking() != EffectSet.Stacking.EACH && !scaledSeen.add(CopyGroup.of(set.stacking(), inst))) {
                continue;
            }
            out.collect(set, "effect/" + inst.instanceId() + "/", Optional.of(inst.instanceId()),
                    Optional.of(inst.implantId()), inst.implantId().toString(), level(pack, state, evaluated, inst),
                    Toggles.offKeys(def.get(), inst));
        }

        ResourceContext ctx = ResourceContext.of(pack, state, evaluated, env.resources());
        for (ResourceDefinition resource : pack.resources().values()) {
            if (!(resource instanceof ResourceDefinition.Allocation allocation)) {
                continue;
            }
            Optional<String> tier = ResourceMath.allocation(allocation, ctx).tier();
            if (tier.isEmpty()) {
                continue;
            }
            for (ResourceDefinition.OverflowTier t : allocation.tiers()) {
                if (t.id().equals(tier.get())) {
                    String prefix = "resource/" + allocation.id().namespace() + "/" + allocation.id().path() + "/"
                            + t.id() + "/";
                    out.collect(t.effects(), prefix, Optional.empty(), Optional.empty(), allocation.id() + "#" + t.id(),
                            1, Set.of());
                }
            }
        }
        if (!deficitsSuspended) {
            for (AnatomicaId ruleId : evaluated.activeDeficits()) {
                DeficitDefinition rule = pack.deficits().get(ruleId);
                if (rule != null) {
                    out.collect(rule.effects(), "deficit/" + ruleId.namespace() + "/" + ruleId.path() + "/",
                            Optional.empty(), Optional.empty(), ruleId.toString(), 1, Set.of());
                }
            }
        }
        out.hooks.replaceAll((kind, list) -> List.copyOf(list));
        return new EffectPlan(out.modifiers, out.effects, List.copyOf(out.immunities), out.conceals, out.hooks);
    }

    /** The copies that count as one; {@code variant} only matters for {@code scaled_per_variant}. */
    public record CopyGroup(EffectSet.Stacking stacking, AnatomicaId implantId, Optional<String> variant) {
        public static CopyGroup of(EffectSet.Stacking stacking, ImplantInstanceRecord inst) {
            return new CopyGroup(stacking, inst.implantId(),
                    stacking == EffectSet.Stacking.SCALED_PER_VARIANT ? inst.variant() : Optional.empty());
        }
    }

    /**
     * The level of {@code inst}'s level-based values, at least 1: effective copies of its implant, or only those of
     * its variant if the definition stacks {@code scaled_per_variant} (Spec 8.2 copy-count scaling).
     */
    public static int level(AnatomicaDataPack pack, BodyState state, EvaluatedBody evaluated, ImplantInstanceRecord inst) {
        EffectSet.Stacking stacking = pack.implant(inst).map(def -> def.effectSet().stacking())
                .orElse(EffectSet.Stacking.EACH);
        CopyGroup group = CopyGroup.of(stacking, inst);
        long copies = state.implants().values().stream()
                .filter(other -> evaluated.isEffective(other.instanceId()) && CopyGroup.of(stacking, other).equals(group))
                .count();
        return (int) Math.max(1L, copies);
    }

    private static final class Collector {
        final AnatomicaDataPack pack;
        final BodyState state;
        final EvaluatedBody evaluated;
        final Requirements.Environment env;
        final Map<String, Modifier> modifiers = new LinkedHashMap<>();
        final Map<AnatomicaId, MobEffect> effects = new LinkedHashMap<>();
        final Set<String> immunities = new LinkedHashSet<>();
        final List<EffectBlock.Conceal> conceals = new ArrayList<>();
        final Map<EffectBlock.HookKind, List<HookSource>> hooks = new EnumMap<>(EffectBlock.HookKind.class);

        Collector(AnatomicaDataPack pack, BodyState state, EvaluatedBody evaluated, Requirements.Environment env) {
            this.pack = pack;
            this.state = state;
            this.evaluated = evaluated;
            this.env = env;
        }

        void collect(EffectSet set, String prefix, Optional<UUID> instanceId, Optional<AnatomicaId> implantId,
                String source, int level, Set<String> off) {
            set.blocks().forEach((key, block) -> {
                if (off.contains(key)) {
                    return;
                }
                Requirements req = set.requirements(key);
                if (block instanceof EffectBlock.Hook hook) {
                    if (!hook.kind().isLifecycle()) {
                        hooks.computeIfAbsent(hook.kind(), k -> new ArrayList<>())
                                .add(new HookSource(instanceId, implantId, source, key, hook, req, level));
                    }
                    return;
                }
                if (!req.test(evaluated, state, pack, implantId, env)) {
                    return;
                }
                switch (block) {
                    case EffectBlock.AttributeModifier mod -> modifiers.put(prefix + key,
                            new Modifier(mod.attribute(), mod.amount().at(level), mod.operation()));
                    case EffectBlock.MobEffect effect -> {
                        int amplifier = (int) Math.max(0, Math.min(MAX_AMPLIFIER, Math.round(effect.amplifier().at(level))));
                        effects.merge(effect.effect(),
                                new MobEffect(effect.effect(), amplifier, effect.ambient(), effect.showParticles()),
                                (a, b) -> b.amplifier() > a.amplifier() ? b : a);
                    }
                    case EffectBlock.EffectImmunity immunity -> immunities.addAll(immunity.effects());
                    case EffectBlock.Conceal conceal -> conceals.add(conceal);
                    case EffectBlock.Fov ignored -> { }
                    case EffectBlock.Zoom ignored -> { }
                    case EffectBlock.CoverSight ignored -> { }
                    case EffectBlock.Hook ignored -> { }
                    case EffectBlock.ProvidesFunction ignored -> { }
                    case EffectBlock.ActiveAbility ignored -> { }
                    case EffectBlock.PreventDeath ignored -> { }
                }
            });
        }
    }

    /**
     * Transient attribute modifiers keyed by modifier path: {@code effect/<instance>/<key>} for implants,
     * {@code resource/<namespace>/<path>/<tier>/<key>} for overflow tiers.
     */
    public Map<String, Modifier> attributeModifiers() {
        return attributeModifiers;
    }

    /** Continuous mob effects by effect ID: the strongest amplifier among all sources. */
    public Map<AnatomicaId, MobEffect> mobEffects() {
        return mobEffects;
    }

    /** Mob effect IDs and {@code #tags} the holder is immune to, in first-seen order. */
    public List<String> immunities() {
        return immunities;
    }

    /** Active {@code conceal} blocks, for {@link io.github.danielosipov.anatomica.core.body.Concealment}. */
    public List<EffectBlock.Conceal> conceals() {
        return conceals;
    }

    public List<HookSource> hooks(EffectBlock.HookKind kind) {
        return hooks.getOrDefault(kind, List.of());
    }

    public boolean isEmpty() {
        return attributeModifiers.isEmpty() && mobEffects.isEmpty() && immunities.isEmpty() && conceals.isEmpty()
                && hooks.isEmpty();
    }
}
