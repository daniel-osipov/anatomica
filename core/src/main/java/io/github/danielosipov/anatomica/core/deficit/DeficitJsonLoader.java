package io.github.danielosipov.anatomica.core.deficit;

import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.condition.Condition;
import io.github.danielosipov.anatomica.core.condition.ConditionParser;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.data.JsonFields;
import io.github.danielosipov.anatomica.core.data.TargetedPatches;
import io.github.danielosipov.anatomica.core.effect.EffectParser;
import io.github.danielosipov.anatomica.core.effect.EffectSet;
import io.github.danielosipov.anatomica.core.effect.EffectTypeRegistry;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Loads {@code anatomica/deficit/} rules and targeted {@code anatomica/deficit_patches/} (Spec 9.1, 14.4). Each
 * invalid rule is reported and skipped.
 *
 * <p>Conditions must use static built-in types, so clients evaluate rules exactly like the server. Effects may mix
 * deficit-only blocks ({@link DeficitConsequence}) with generic {@code attribute_modifier} and {@code mob_effect}.
 */
public final class DeficitJsonLoader {
    public static final int SCHEMA_VERSION = 1;
    public static final AnatomicaId DEFAULT_TWO_HANDED_TAG = CoreIds.id("two_handed");

    static final AnatomicaId LOCOMOTION = CoreIds.id("locomotion");
    static final AnatomicaId LOCK_SLOT = CoreIds.id("lock_slot");
    static final AnatomicaId MISSING_HAND = CoreIds.id("missing_hand");
    static final AnatomicaId BLOCK_TWO_HANDED = CoreIds.id("block_two_handed");
    static final AnatomicaId ARMLESS = CoreIds.id("armless");
    static final AnatomicaId NO_NUTRITION = CoreIds.id("no_nutrition");
    static final AnatomicaId SIGHT_LOSS = CoreIds.id("sight_loss");
    static final AnatomicaId HEARING_LOSS = CoreIds.id("hearing_loss");
    static final AnatomicaId LETHAL = CoreIds.id("lethal");
    static final AnatomicaId NO_BREATHING = CoreIds.id("no_breathing");
    static final AnatomicaId DAMAGE_TAKEN = CoreIds.id("damage_taken");

    private static final int MAX_SLOT = 8;

    private DeficitJsonLoader() {}

    public static Map<AnatomicaId, DeficitDefinition> load(Map<AnatomicaId, NamedJson> files, List<NamedJson> patches,
            ConditionParser conditions, EffectParser effects, Consumer<String> errors) {
        TargetedPatches.Result patched = TargetedPatches.apply(files, patches, "deficit", errors);
        Map<AnatomicaId, DeficitDefinition> out = new LinkedHashMap<>();
        for (Map.Entry<AnatomicaId, NamedJson> entry : patched.merged().entrySet()) {
            try {
                out.put(entry.getKey(), parse(entry.getKey(), entry.getValue(), conditions, effects));
            } catch (DataValidationException ex) {
                errors.accept("Skipping deficit '" + entry.getKey() + "': " + ex.getMessage());
            }
        }
        return out;
    }

    /**
     * Parses one merged rule; clients re-parse synced rules with this.
     *
     * @throws DataValidationException naming the file and field of the first problem
     */
    public static DeficitDefinition parse(AnatomicaId id, NamedJson named, ConditionParser conditions,
            EffectParser effects) {
        JsonFields f = JsonFields.of(named);
        f.requireSchemaVersion(SCHEMA_VERSION);
        Condition condition = conditions.parse(f.source(), "condition",
                f.raw("condition").orElseThrow(() -> f.error("condition", "Missing deficit condition")));

        Map<String, DeficitConsequence> consequences = new LinkedHashMap<>();
        JsonObject generic = new JsonObject();
        f.objects("effects").forEach((key, block) -> {
            AnatomicaId type = block.id("type");
            if (type.equals(EffectTypeRegistry.ATTRIBUTE_MODIFIER) || type.equals(EffectTypeRegistry.MOB_EFFECT)) {
                generic.add(key, block.json());
            } else {
                consequences.put(key, consequence(block, type));
            }
        });
        EffectSet effectSet = generic.isEmpty() ? EffectSet.EMPTY
                : effects.parseTierEffects(f.source(), "effects", generic);
        boolean vital = f.bool("vital", false)
                || consequences.values().stream().anyMatch(DeficitConsequence.Lethal.class::isInstance);
        return new DeficitDefinition(id, condition, f.optionalInteger("priority").orElse(0), f.idSet("replaces"),
                consequences, effectSet, vital, named.json());
    }

    private static DeficitConsequence consequence(JsonFields f, AnatomicaId type) {
        if (type.equals(LOCOMOTION)) {
            return new DeficitConsequence.Locomotion(
                    f.choice("profile", DeficitConsequence.LocomotionProfile::fromWire));
        }
        if (type.equals(LOCK_SLOT)) {
            Set<DeficitConsequence.EquipmentSlot> slots = EnumSet.noneOf(DeficitConsequence.EquipmentSlot.class);
            f.stringList("slots").forEach(raw ->
                    slots.add(f.check("slots", () -> DeficitConsequence.EquipmentSlot.fromWire(raw))));
            return new DeficitConsequence.LockSlot(slots);
        }
        if (type.equals(MISSING_HAND)) {
            DeficitConsequence.Side side = side(f);
            if (side == DeficitConsequence.Side.BOTH) {
                throw f.error("side", "Expected \"left\" or \"right\"");
            }
            return new DeficitConsequence.MissingHand(side);
        }
        if (type.equals(BLOCK_TWO_HANDED)) {
            return new DeficitConsequence.BlockTwoHanded(f.optionalId("tag").orElse(DEFAULT_TWO_HANDED_TAG));
        }
        if (type.equals(ARMLESS)) {
            return new DeficitConsequence.Armless((float) f.nonNegative("headbutt_damage"),
                    f.integer("mouth_slot", 0, MAX_SLOT));
        }
        if (type.equals(NO_NUTRITION)) {
            return new DeficitConsequence.NoNutrition(f.bool("block_eating", false));
        }
        if (type.equals(SIGHT_LOSS)) {
            return new DeficitConsequence.SightLoss(side(f));
        }
        if (type.equals(HEARING_LOSS)) {
            return new DeficitConsequence.HearingLoss(side(f));
        }
        if (type.equals(LETHAL)) {
            return new DeficitConsequence.Lethal(f.has("grace_ticks")
                    ? OptionalLong.of(f.positiveInt("grace_ticks")) : OptionalLong.empty());
        }
        if (type.equals(NO_BREATHING)) {
            return new DeficitConsequence.NoBreathing(
                    f.has("damage") ? OptionalDouble.of(f.positive("damage")) : OptionalDouble.empty(),
                    f.bool("respect_water_breathing", true));
        }
        if (type.equals(DAMAGE_TAKEN)) {
            return new DeficitConsequence.DamageTaken(
                    f.has("scale") ? OptionalDouble.of(f.nonNegative("scale")) : OptionalDouble.empty(),
                    optionalIdOrTags(f, "damage_types"), optionalIdOrTags(f, "except_damage_types"));
        }
        throw f.error("type", "Type '" + type + "' is not allowed in deficit rules"
                + " (deficit blocks, attribute_modifier and mob_effect only)");
    }

    private static DeficitConsequence.Side side(JsonFields f) {
        return f.choice("side", DeficitConsequence.Side::fromWire);
    }

    private static Optional<List<String>> optionalIdOrTags(JsonFields f, String key) {
        return f.has(key) ? Optional.of(f.idOrTagList(key, false)) : Optional.empty();
    }
}
