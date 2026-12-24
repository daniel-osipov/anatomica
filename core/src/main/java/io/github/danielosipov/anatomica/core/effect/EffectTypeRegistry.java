package io.github.danielosipov.anatomica.core.effect;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Immutable map of mod-registered effect action types (Spec 17.2 {@code anatomica:effect_type}). In M3 custom types
 * are actions: they run inside hooks and abilities. Built-in block and action IDs are reserved.
 */
public final class EffectTypeRegistry {
    /** Parses one custom action object into an opaque handle run later by the platform layer. */
    @FunctionalInterface
    public interface ActionFactory {
        /**
         * @param source source file name for error messages
         * @param field JSON field path of {@code json}
         * @param json the action object (including {@code type})
         * @return a non-null handle
         */
        Object create(String source, String field, JsonObject json);
    }

    public static final AnatomicaId PROVIDES_FUNCTION = CoreIds.id("provides_function");
    public static final AnatomicaId ATTRIBUTE_MODIFIER = CoreIds.id("attribute_modifier");
    public static final AnatomicaId MOB_EFFECT = CoreIds.id("mob_effect");
    public static final AnatomicaId ACTIVE_ABILITY = CoreIds.id("active_ability");
    public static final AnatomicaId PREVENT_DEATH = CoreIds.id("prevent_death");
    public static final AnatomicaId APPLY_MOB_EFFECT = CoreIds.id("apply_mob_effect");
    public static final AnatomicaId DISABLE = CoreIds.id("disable");
    public static final AnatomicaId RESOURCE_CHANGE = CoreIds.id("resource_change");
    public static final AnatomicaId EFFECT_IMMUNITY = CoreIds.id("effect_immunity");
    public static final AnatomicaId CONCEAL = CoreIds.id("conceal");
    public static final AnatomicaId FOV = CoreIds.id("fov");
    public static final AnatomicaId COVER_SIGHT = CoreIds.id("cover_sight");
    public static final AnatomicaId ZOOM = CoreIds.id("zoom");
    public static final AnatomicaId DAMAGE = CoreIds.id("damage");
    public static final AnatomicaId HEAL = CoreIds.id("heal");
    public static final AnatomicaId REMOVE_MOB_EFFECT = CoreIds.id("remove_mob_effect");
    public static final AnatomicaId AIR = CoreIds.id("air");
    public static final AnatomicaId FOOD = CoreIds.id("food");
    public static final AnatomicaId IMPULSE = CoreIds.id("impulse");
    public static final AnatomicaId IGNITE = CoreIds.id("ignite");
    public static final AnatomicaId EXTINGUISH = CoreIds.id("extinguish");
    public static final AnatomicaId RUN_FUNCTION = CoreIds.id("run_function");
    public static final AnatomicaId PROCEDURE = CoreIds.id("procedure");
    /** Built-in action parsed by the platform with Vanilla's codec (registered through {@link #with}). */
    public static final AnatomicaId PLAY_SOUND = CoreIds.id("play_sound");
    /** Built-in action parsed by the platform with Vanilla's codec (registered through {@link #with}). */
    public static final AnatomicaId SPAWN_PARTICLES = CoreIds.id("spawn_particles");

    /** Built-in action types parsed by this module. */
    public static final Set<AnatomicaId> CORE_ACTIONS = Set.of(APPLY_MOB_EFFECT, DISABLE, RESOURCE_CHANGE, DAMAGE, HEAL,
            REMOVE_MOB_EFFECT, AIR, FOOD, IMPULSE, IGNITE, EXTINGUISH, RUN_FUNCTION, PROCEDURE);

    /** Every built-in block and action type ID parsed by this module. */
    public static final Set<AnatomicaId> BUILT_INS;

    static {
        Set<AnatomicaId> ids = new LinkedHashSet<>(Set.of(PROVIDES_FUNCTION, ATTRIBUTE_MODIFIER,
                MOB_EFFECT, ACTIVE_ABILITY, PREVENT_DEATH, EFFECT_IMMUNITY, CONCEAL, FOV, ZOOM,
                COVER_SIGHT));
        ids.addAll(CORE_ACTIONS);
        for (EffectBlock.HookKind kind : EffectBlock.HookKind.values()) {
            ids.add(CoreIds.id(kind.typePath()));
        }
        BUILT_INS = Set.copyOf(ids);
    }

    private final Map<AnatomicaId, ActionFactory> actions;

    private EffectTypeRegistry(Map<AnatomicaId, ActionFactory> actions) {
        this.actions = Map.copyOf(actions);
    }

    public static EffectTypeRegistry builtIns() {
        return new EffectTypeRegistry(Map.of());
    }

    /**
     * Returns a copy with a custom action type registered.
     *
     * @throws IllegalArgumentException if {@code id} is built in or already registered
     */
    public EffectTypeRegistry with(AnatomicaId id, ActionFactory factory) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(factory, "factory");
        if (BUILT_INS.contains(id) || actions.containsKey(id)) {
            throw new IllegalArgumentException("Effect type '" + id + "' is already registered");
        }
        Map<AnatomicaId, ActionFactory> next = new LinkedHashMap<>(actions);
        next.put(id, factory);
        return new EffectTypeRegistry(next);
    }

    public Optional<ActionFactory> action(AnatomicaId id) {
        return Optional.ofNullable(actions.get(id));
    }
}
