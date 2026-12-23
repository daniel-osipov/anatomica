package io.github.danielosipov.anatomica.core.effect;

import static io.github.danielosipov.anatomica.core.effect.EffectJson.levelValue;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.data.JsonFields;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/** Parses the actions that run inside hooks and abilities (Spec 8.2). */
final class EffectActionParser {
    private final EffectTypeRegistry types;
    private final EffectParser.Options options;
    private final Consumer<String> warnings;

    EffectActionParser(EffectTypeRegistry types, EffectParser.Options options, Consumer<String> warnings) {
        this.types = types;
        this.options = options;
        this.warnings = warnings;
    }

    boolean isAction(AnatomicaId type) {
        return EffectTypeRegistry.CORE_ACTIONS.contains(type) || types.action(type).isPresent();
    }

    /** Parses the {@code actions} object of a hook or ability, keyed by action key. */
    Map<String, EffectAction> actions(JsonFields f) {
        return actions(f, "actions");
    }

    /** Parses the actions in {@code field}, keyed by action key. */
    Map<String, EffectAction> actions(JsonFields f, String field) {
        Map<String, EffectAction> out = new LinkedHashMap<>();
        f.objects(field).forEach((key, action) ->
                action(action, action.id("type")).ifPresent(a -> out.put(key, a)));
        return out;
    }

    private Optional<EffectAction> action(JsonFields f, AnatomicaId type) {
        if (type.equals(EffectTypeRegistry.APPLY_MOB_EFFECT)) {
            AnatomicaId effect = f.id("effect");
            LevelValue duration = levelValue(f, "duration");
            LevelValue amplifier = levelValue(f, "amplifier", 0.0);
            EffectAction.Target target = target(f);
            if (!mobEffectKnown(f, effect)) {
                return Optional.empty();
            }
            return Optional.of(new EffectAction.ApplyMobEffect(effect, duration, amplifier, target));
        }
        if (type.equals(EffectTypeRegistry.DAMAGE)) {
            return Optional.of(new EffectAction.Damage(
                    levelValue(f, "amount"),
                    f.id("damage_type"), target(f)));
        }
        if (type.equals(EffectTypeRegistry.HEAL)) {
            return Optional.of(new EffectAction.Heal(
                    levelValue(f, "amount"), target(f)));
        }
        if (type.equals(EffectTypeRegistry.REMOVE_MOB_EFFECT)) {
            return Optional.of(new EffectAction.RemoveMobEffect(f.idOrTagList("effects", true),
                    target(f)));
        }
        if (type.equals(EffectTypeRegistry.AIR)) {
            boolean set = f.either("mode", "set", "add", false);
            return Optional.of(new EffectAction.Air(
                    levelValue(f, "amount"), set,
                    target(f)));
        }
        if (type.equals(EffectTypeRegistry.FOOD)) {
            return Optional.of(new EffectAction.Food(levelValue(f, "hunger", 0.0),
                    levelValue(f, "saturation", 0.0), levelValue(f, "exhaustion", 0.0),
                    target(f)));
        }
        if (type.equals(EffectTypeRegistry.IMPULSE)) {
            double[] xyz = f.vec3("vector");
            boolean look = f.either("relative_to", "look", "world", false);
            return Optional.of(new EffectAction.Impulse(xyz[0], xyz[1], xyz[2], levelValue(f, "scale", 1.0),
                    look, target(f)));
        }
        if (type.equals(EffectTypeRegistry.IGNITE)) {
            return Optional.of(new EffectAction.Ignite(
                    levelValue(f, "duration"), target(f)));
        }
        if (type.equals(EffectTypeRegistry.EXTINGUISH)) {
            return Optional.of(new EffectAction.Extinguish(target(f)));
        }
        if (type.equals(EffectTypeRegistry.RUN_FUNCTION)) {
            return Optional.of(new EffectAction.RunFunction(f.id("function"),
                    target(f)));
        }
        if (type.equals(EffectTypeRegistry.DISABLE)) {
            EffectAction.DisableTarget target = f.choice("target", EffectAction.DisableTarget.SELF,
                    EffectAction.DisableTarget.values(), EffectAction.DisableTarget::wireName);
            Optional<AnatomicaId> id = target == EffectAction.DisableTarget.SELF
                    ? Optional.empty()
                    : Optional.of(f.id("id"));
            boolean random = f.either("select", "random", "all", false);
            long duration = f.integer("duration", 1, Integer.MAX_VALUE);
            return Optional.of(new EffectAction.Disable(target, id, random, duration));
        }
        if (type.equals(EffectTypeRegistry.RESOURCE_CHANGE)) {
            return Optional.of(new EffectAction.ResourceChange(f.id("resource"),
                    levelValue(f, "amount")));
        }
        if (type.equals(EffectTypeRegistry.PROCEDURE)) {
            return Optional.of(SurgeryParser.parse(f));
        }
        Optional<EffectTypeRegistry.ActionFactory> factory = types.action(type);
        if (factory.isPresent()) {
            Object handle;
            try {
                handle = factory.get().create(f.source(), f.path(), f.json().deepCopy());
            } catch (DataValidationException ex) {
                throw ex;
            } catch (RuntimeException ex) {
                throw f.error(String.valueOf(ex.getMessage()));
            }
            if (handle == null) {
                throw f.error("Effect type '" + type + "' returned no action");
            }
            return Optional.of(new EffectAction.Custom(type, handle));
        }
        if (options.lenientActions()) {
            return Optional.of(new EffectAction.Opaque(type));
        }
        if (EffectTypeRegistry.BUILT_INS.contains(type)) {
            throw f.error("type", "Effect block '" + type + "' is not an action");
        }
        throw f.error("type", "Unknown action type '" + type + "'");
    }

    boolean mobEffectKnown(JsonFields f, AnatomicaId effect) {
        if (options.mobEffectExists().test(effect)) {
            return true;
        }
        warnings.accept("Skipping effect '" + f.path() + "' in '" + f.source() + "': mob effect '" + effect + "' is not registered");
        return false;
    }

    private static EffectAction.Target target(JsonFields f) {
        return f.choice("target", EffectAction.Target.SELF, EffectAction.Target.values(),
                EffectAction.Target::wireName);
    }
}
