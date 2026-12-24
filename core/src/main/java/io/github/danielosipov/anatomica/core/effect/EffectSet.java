package io.github.danielosipov.anatomica.core.effect;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.AbilityDefinition;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Parsed effect blocks keyed by their JSON key, in declaration order, with each block's server-only
 * {@link Requirements} and the implant's copy-count {@link Stacking} (Spec 8.2).
 */
public record EffectSet(Map<String, EffectBlock> blocks, Map<String, Requirements> requirements, Stacking stacking) {
    public static final EffectSet EMPTY = new EffectSet(Map.of());

    /** How duplicate copies of an implant apply their continuous effects and hooks. */
    public enum Stacking {
        /** Every copy applies separately (default). */
        EACH("each"),
        /** Only the first active copy applies, with level-based values at the number of active copies. */
        SCALED("scaled"),
        /** Like {@link #SCALED}, but each variant scales on its own copies (Spec 5.1, 8.2). */
        SCALED_PER_VARIANT("scaled_per_variant");

        private final String wireName;

        Stacking(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }
    }

    public EffectSet {
        blocks = Collections.unmodifiableMap(new LinkedHashMap<>(blocks));
        Map<String, Requirements> nonEmpty = new LinkedHashMap<>();
        requirements.forEach((key, req) -> {
            if (!req.isEmpty()) {
                nonEmpty.put(key, req);
            }
        });
        requirements = Collections.unmodifiableMap(nonEmpty);
        Objects.requireNonNull(stacking, "stacking");
    }

    /** Blocks without requirements, stacking {@code each}. */
    public EffectSet(Map<String, EffectBlock> blocks) {
        this(blocks, Map.of(), Stacking.EACH);
    }

    /** The requirements of the block at {@code key} ({@link Requirements#NONE} if it has none). */
    public Requirements requirements(String key) {
        return requirements.getOrDefault(key, Requirements.NONE);
    }

    public EffectSet withStacking(Stacking newStacking) {
        return new EffectSet(blocks, requirements, newStacking);
    }

    /** {@code effect_immunity} blocks keyed by their effect key. */
    public Map<String, EffectBlock.EffectImmunity> immunities() {
        return ofType(EffectBlock.EffectImmunity.class);
    }

    public Set<AnatomicaId> providedFunctions() {
        Set<AnatomicaId> out = new LinkedHashSet<>();
        for (EffectBlock block : blocks.values()) {
            if (block instanceof EffectBlock.ProvidesFunction pf) {
                out.add(pf.function());
            }
        }
        return out;
    }

    public Map<String, EffectBlock.AttributeModifier> attributeModifiers() {
        return ofType(EffectBlock.AttributeModifier.class);
    }

    public Map<String, EffectBlock.MobEffect> mobEffects() {
        return ofType(EffectBlock.MobEffect.class);
    }

    public Map<String, EffectBlock.Hook> hooks(EffectBlock.HookKind kind) {
        Map<String, EffectBlock.Hook> out = new LinkedHashMap<>();
        ofType(EffectBlock.Hook.class).forEach((key, hook) -> {
            if (hook.kind() == kind) {
                out.put(key, hook);
            }
        });
        return out;
    }

    /** {@code prevent_death} blocks keyed by their effect key. */
    public Map<String, EffectBlock.PreventDeath> preventDeaths() {
        return ofType(EffectBlock.PreventDeath.class);
    }

    /** {@code fov} blocks keyed by their effect key. */
    public Map<String, EffectBlock.Fov> fovs() {
        return ofType(EffectBlock.Fov.class);
    }

    /** {@code zoom} blocks keyed by their effect key. */
    public Map<String, EffectBlock.Zoom> zooms() {
        return ofType(EffectBlock.Zoom.class);
    }

    /** {@code cover_sight} blocks keyed by their effect key. */
    public Map<String, EffectBlock.CoverSight> sightCovers() {
        return ofType(EffectBlock.CoverSight.class);
    }

    /** Active abilities keyed by ability ID. */
    public Map<AnatomicaId, AbilityDefinition> abilities() {
        Map<AnatomicaId, AbilityDefinition> out = new LinkedHashMap<>();
        ofType(EffectBlock.ActiveAbility.class).values().forEach(a -> out.put(a.ability().id(), a.ability()));
        return out;
    }

    public boolean isEmpty() {
        return blocks.isEmpty();
    }

    private <T extends EffectBlock> Map<String, T> ofType(Class<T> type) {
        Map<String, T> out = new LinkedHashMap<>();
        blocks.forEach((key, block) -> {
            if (type.isInstance(block)) {
                out.put(key, type.cast(block));
            }
        });
        return out;
    }
}
