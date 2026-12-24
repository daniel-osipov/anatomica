package io.github.danielosipov.anatomica.core.effect;

import java.util.function.Function;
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
    /** Every built-in action but {@code apply_mob_effect}, which may be skipped. */
    private static final Map<AnatomicaId, Function<JsonFields, EffectAction>> READERS = Map.ofEntries(
            Map.entry(EffectTypeRegistry.DAMAGE, f ->
                    new EffectAction.Damage(levelValue(f, "amount"), f.id("damage_type"), target(f))),
            Map.entry(EffectTypeRegistry.HEAL, f -> new EffectAction.Heal(levelValue(f, "amount"), target(f))),
            Map.entry(EffectTypeRegistry.REMOVE_MOB_EFFECT, f ->
                    new EffectAction.RemoveMobEffect(f.idOrTagList("effects", true), target(f))),
            Map.entry(EffectTypeRegistry.AIR, EffectActionParser::air),
            Map.entry(EffectTypeRegistry.FOOD, f -> new EffectAction.Food(levelValue(f, "hunger", 0.0),
                    levelValue(f, "saturation", 0.0), levelValue(f, "exhaustion", 0.0), target(f))),
            Map.entry(EffectTypeRegistry.IMPULSE, EffectActionParser::impulse),
            Map.entry(EffectTypeRegistry.IGNITE, f -> new EffectAction.Ignite(levelValue(f, "duration"), target(f))),
            Map.entry(EffectTypeRegistry.EXTINGUISH, f -> new EffectAction.Extinguish(target(f))),
            Map.entry(EffectTypeRegistry.RUN_FUNCTION, f -> new EffectAction.RunFunction(f.id("function"), target(f))),
            Map.entry(EffectTypeRegistry.DISABLE, EffectActionParser::disable),
            Map.entry(EffectTypeRegistry.RESOURCE_CHANGE, f ->
                    new EffectAction.ResourceChange(f.id("resource"), levelValue(f, "amount"))),
            Map.entry(EffectTypeRegistry.PROCEDURE, SurgeryParser::parse));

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
            return applyMobEffect(f);
        }
        Function<JsonFields, EffectAction> reader = READERS.get(type);
        if (reader != null) {
            return Optional.of(reader.apply(f));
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

    private Optional<EffectAction> applyMobEffect(JsonFields f) {
        AnatomicaId effect = f.id("effect");
        LevelValue duration = levelValue(f, "duration");
        LevelValue amplifier = levelValue(f, "amplifier", 0.0);
        EffectAction.Target target = target(f);
        if (!mobEffectKnown(f, effect)) {
            return Optional.empty();
        }
        return Optional.of(new EffectAction.ApplyMobEffect(effect, duration, amplifier, target));
    }

    private static EffectAction.Air air(JsonFields f) {
        boolean set = f.either("mode", "set", "add", false);
        return new EffectAction.Air(levelValue(f, "amount"), set, target(f));
    }

    private static EffectAction.Impulse impulse(JsonFields f) {
        double[] xyz = f.vec3("vector");
        boolean look = f.either("relative_to", "look", "world", false);
        return new EffectAction.Impulse(xyz[0], xyz[1], xyz[2], levelValue(f, "scale", 1.0), look, target(f));
    }

    private static EffectAction.Disable disable(JsonFields f) {
        EffectAction.DisableTarget target = f.choice("target", EffectAction.DisableTarget.SELF,
                EffectAction.DisableTarget.values(), EffectAction.DisableTarget::wireName);
        Optional<AnatomicaId> id = target == EffectAction.DisableTarget.SELF
                ? Optional.empty()
                : Optional.of(f.id("id"));
        boolean random = f.either("select", "random", "all", false);
        return new EffectAction.Disable(target, id, random, f.integer("duration", 1, Integer.MAX_VALUE));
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
