package io.github.danielosipov.anatomica.core.effect;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.ability.AbilityDefinition;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;

/**
 * One built-in effect building block of an implant or overflow tier (Spec 8.1, 8.2).
 */
public sealed interface EffectBlock {
    /** Vanilla attribute modifier operations, by their JSON names. */
    enum Operation {
        ADD_VALUE("add_value"), ADD_MULTIPLIED_BASE("add_multiplied_base"), ADD_MULTIPLIED_TOTAL("add_multiplied_total");

        private final String wireName;

        Operation(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }
    }

    /**
     * Events an implant can hook; {@code on_death} runs when the holder really dies, before death routing.
     * {@code on_incoming_damage} runs before damage is applied and may change it (Spec 8.1). Lifecycle hooks
     * (Spec 8.2) are implant-only and run from the definition, also while the instance is inactive.
     */
    enum HookKind {
        DAMAGE_TAKEN("on_damage_taken"), ATTACK("on_attack"), JUMP("on_jump"), EAT("on_eat"), TICK("on_tick"),
        DEATH("on_death"), INCOMING_DAMAGE("on_incoming_damage"), INSTALL("on_install"), REMOVE("on_remove"),
        INACTIVE("on_inactive"), ACTIVE("on_active"), RESPAWN("on_respawn");

        private final String typePath;

        HookKind(String typePath) {
            this.typePath = typePath;
        }

        /** The block type path in the {@code anatomica} namespace. */
        public String typePath() {
            return typePath;
        }

        /** Whether the hook receives a damage source and accepts a {@code damage_types} filter. */
        public boolean isDamage() {
            return this == DAMAGE_TAKEN || this == ATTACK || this == INCOMING_DAMAGE;
        }

        /** Whether the hook belongs to the instance lifecycle (implants only). */
        public boolean isLifecycle() {
            return this == INSTALL || this == REMOVE || this == INACTIVE || this == ACTIVE || this == RESPAWN;
        }
    }

    /** {@code anatomica:provides_function}. */
    record ProvidesFunction(AnatomicaId function) implements EffectBlock {
        public ProvidesFunction {
            Objects.requireNonNull(function, "function");
        }
    }

    /** {@code anatomica:attribute_modifier}: a transient modifier, present while the source is active. */
    record AttributeModifier(AnatomicaId attribute, LevelValue amount, Operation operation) implements EffectBlock {
        public AttributeModifier {
            Objects.requireNonNull(attribute, "attribute");
            Objects.requireNonNull(amount, "amount");
            Objects.requireNonNull(operation, "operation");
        }
    }

    /** {@code anatomica:mob_effect}: a continuously refreshed mob effect, present while the source is active. */
    record MobEffect(AnatomicaId effect, LevelValue amplifier, boolean ambient, boolean showParticles)
            implements EffectBlock {
        public MobEffect {
            Objects.requireNonNull(effect, "effect");
            Objects.requireNonNull(amplifier, "amplifier");
        }
    }

    /**
     * {@code anatomica:effect_immunity}: matching mob effects (IDs or {@code #tags}) cannot be applied and are removed
     * when the block becomes active (Spec 8.2).
     */
    record EffectImmunity(List<String> effects) implements EffectBlock {
        public EffectImmunity {
            effects = List.copyOf(effects);
        }
    }

    /** What other players see in place of a concealed part, by its JSON name. */
    enum ShowAs {
        /** A natural limb in the holder's own skin. */
        NATURAL("natural"),
        /** A missing limb. */
        HIDDEN("hidden");

        private final String wireName;

        ShowAs(String wireName) {
            this.wireName = wireName;
        }

        public static ShowAs fromWire(String value) {
            for (ShowAs as : values()) {
                if (as.wireName.equals(value)) {
                    return as;
                }
            }
            throw new IllegalArgumentException("Expected \"natural\" or \"hidden\"");
        }
    }

    /**
     * {@code anatomica:conceal}: removes matching implants and parts from the appearance other players receive
     * (Spec 11.6).
     *
     * @param implants implant IDs or {@code #tags}; a limb replaced by a match is concealed like a named part
     * @param parts part IDs; {@code anatomica:skin} conceals the skinless look, other internal parts have no effect
     * @param showAs what a concealed limb looks like
     */
    record Conceal(List<String> implants, Set<AnatomicaId> parts, ShowAs showAs) implements EffectBlock {
        public Conceal {
            implants = List.copyOf(implants);
            parts = Set.copyOf(parts);
            Objects.requireNonNull(showAs, "showAs");
        }
    }

    /**
     * The result of an {@code on_incoming_damage} hook (Spec 8.1): {@code cancel} wins, then every {@code add}, then the
     * product of every {@code scale}; {@code reflect} is the fraction dealt back to the attacker.
     */
    record IncomingResult(boolean cancel, Optional<LevelValue> scale, Optional<LevelValue> add,
            Optional<LevelValue> reflect) {
        public static final IncomingResult NONE = new IncomingResult(false, Optional.empty(), Optional.empty(),
                Optional.empty());

        public IncomingResult {
            Objects.requireNonNull(scale, "scale");
            Objects.requireNonNull(add, "add");
            Objects.requireNonNull(reflect, "reflect");
        }
    }

    /**
     * An event hook running {@code actions} with probability {@code chance}; {@code intervalTicks} applies to
     * {@link HookKind#TICK} only (0 otherwise). Damage hooks may filter by {@code damageTypes} (IDs or {@code #tags},
     * empty matches all); {@code on_incoming_damage} may carry a {@code result}.
     */
    record Hook(HookKind kind, int intervalTicks, double chance, List<String> damageTypes,
            Optional<IncomingResult> result, Map<String, EffectAction> actions) implements EffectBlock {
        public Hook {
            Objects.requireNonNull(kind, "kind");
            damageTypes = List.copyOf(damageTypes);
            Objects.requireNonNull(result, "result");
            actions = Collections.unmodifiableMap(new LinkedHashMap<>(actions));
        }

        /** A hook without damage filter or result. */
        public Hook(HookKind kind, int intervalTicks, double chance, Map<String, EffectAction> actions) {
            this(kind, intervalTicks, chance, List.of(), Optional.empty(), actions);
        }
    }

    /** {@code anatomica:fov} (implants only): multiplies the owner's field of view; the client applies it. */
    record Fov(double multiplier) implements EffectBlock {}

    /** What covers the screen while zooming, by its JSON name. */
    enum ZoomOverlay {
        NONE("none"), VIGNETTE("vignette"), SPYGLASS("spyglass");

        private final String wireName;

        ZoomOverlay(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }
    }

    /**
     * {@code anatomica:zoom} (implants only): a zoom the owner triggers like an ability; it runs on the client alone.
     *
     * @param levels FOV factors in {@code (0, 1]}; the first one applies when the zoom starts
     * @param toggle whether a press switches it, instead of zooming while the key is held
     * @param scroll whether the mouse wheel changes the level
     * @param sensitivity turn speed factor while zoomed; empty follows the level
     * @param transitionTicks duration of a level change; empty uses {@code model/view.json}
     * @param hideHand whether the first-person hand is hidden
     * @param firstPersonOnly whether changing to third person ends the zoom
     */
    record Zoom(List<Double> levels, boolean toggle, boolean scroll, Optional<Double> sensitivity,
            OptionalInt transitionTicks, boolean hideHand, boolean firstPersonOnly, ZoomOverlay overlay,
            Optional<AnatomicaId> soundIn, Optional<AnatomicaId> soundOut) implements EffectBlock {
        public Zoom {
            levels = List.copyOf(levels);
            Objects.requireNonNull(sensitivity, "sensitivity");
            Objects.requireNonNull(transitionTicks, "transitionTicks");
            Objects.requireNonNull(overlay, "overlay");
            Objects.requireNonNull(soundIn, "soundIn");
            Objects.requireNonNull(soundOut, "soundOut");
        }
    }

    /** Which half of the screen a cover darkens, by its JSON name. */
    enum CoverSide {
        /** The side of the part or slot the implant is on. */
        HOST("host"), LEFT("left"), RIGHT("right"), BOTH("both");

        private final String wireName;

        CoverSide(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }
    }

    /**
     * {@code anatomica:cover_sight} (implants only): darkens the owner's screen like a missing eye, without a deficit.
     *
     * @param coverage fraction of the screen width; empty uses {@code model/sight.json}
     * @param softEdge fraction of the screen width for the gradient; empty uses {@code model/sight.json}
     */
    record CoverSight(CoverSide side, OptionalDouble coverage, OptionalDouble softEdge) implements EffectBlock {
        public CoverSight {
            Objects.requireNonNull(side, "side");
            Objects.requireNonNull(coverage, "coverage");
            Objects.requireNonNull(softEdge, "softEdge");
        }
    }

    /** {@code anatomica:active_ability}. */
    record ActiveAbility(AbilityDefinition ability) implements EffectBlock {
        public ActiveAbility {
            Objects.requireNonNull(ability, "ability");
        }
    }

    /**
     * {@code anatomica:prevent_death} (implants only): cancels a death that a Totem did not prevent, leaves the holder at
     * {@code health}, runs {@code actions}, then cannot trigger again for {@code cooldownTicks} ({@code world_time}).
     */
    record PreventDeath(float health, long cooldownTicks, Map<String, EffectAction> actions) implements EffectBlock {
        public PreventDeath {
            if (!(health > 0.0F) || !Float.isFinite(health)) {
                throw new IllegalArgumentException("health must be > 0");
            }
            if (cooldownTicks < 0L) {
                throw new IllegalArgumentException("cooldownTicks must be >= 0");
            }
            actions = Collections.unmodifiableMap(new LinkedHashMap<>(actions));
        }
    }
}
