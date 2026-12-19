package io.github.danielosipov.anatomica.core.death;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyEvaluator;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.EvaluatedBody;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.ability.Toggles;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.effect.Requirements;
import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Chooses the {@code prevent_death} block that cancels a death (Spec 8.2): the first ready block of an effective
 * implant, in install order. Inactive implants and blocks on cooldown do not save.
 */
public final class DeathPrevention {
    private DeathPrevention() {}

    /**
     * @param key the block's key in the implant's {@code effects}
     * @param updated the body with the block's cooldown started
     */
    public record Save(UUID instanceId, String key, EffectBlock.PreventDeath block, BodyState updated) {
        public Save {
            Objects.requireNonNull(instanceId, "instanceId");
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(block, "block");
            Objects.requireNonNull(updated, "updated");
        }
    }

    /** Chooses without clocks and with every predicate holding. */
    public static Optional<Save> choose(AnatomicaDataPack pack, BodyState state, UUID ownerId, long worldTime) {
        return choose(pack, state, ownerId, worldTime, Requirements.Environment.NONE);
    }

    /** Blocks a toggle switched off and blocks whose requirements fail do not save (Spec 8.2, 8.3). */
    public static Optional<Save> choose(AnatomicaDataPack pack, BodyState state, UUID ownerId, long worldTime,
            Requirements.Environment env) {
        EvaluatedBody evaluated = BodyEvaluator.evaluate(state, pack, ownerId);
        for (ImplantInstanceRecord inst : state.implants().values()) {
            Optional<ImplantDefinition> def = pack.implant(inst);
            if (def.isEmpty() || !evaluated.isEffective(inst.instanceId())) {
                continue;
            }
            for (Map.Entry<String, EffectBlock.PreventDeath> e : def.get().effectSet().preventDeaths().entrySet()) {
                AnatomicaId cooldownKey = cooldownKey(e.getKey());
                if (inst.abilityCooldowns().getOrDefault(cooldownKey, Long.MIN_VALUE) > worldTime
                        || Toggles.isOff(def.get(), inst, e.getKey())
                        || !def.get().effectSet().requirements(e.getKey()).test(evaluated, state, pack,
                                Optional.of(inst.implantId()), env)) {
                    continue;
                }
                Map<AnatomicaId, Long> cooldowns = new LinkedHashMap<>(inst.abilityCooldowns());
                cooldowns.put(cooldownKey, worldTime + e.getValue().cooldownTicks());
                BodyState updated = state.withImplant(inst.withAbilityCooldowns(cooldowns));
                return Optional.of(new Save(inst.instanceId(), e.getKey(), e.getValue(), updated));
            }
        }
        return Optional.empty();
    }

    /** {@code anatomica:prevent_death/<key>}, with characters IDs do not allow replaced by {@code _}. */
    static AnatomicaId cooldownKey(String key) {
        return CoreIds.id("prevent_death/" + key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_"));
    }
}
