package io.github.danielosipov.anatomica.core.implant;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.body.BodyClock;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.MaturationRecord;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.BodyJsonCodec;
import io.github.danielosipov.anatomica.core.maturation.MaturationDefinition;
import io.github.danielosipov.anatomica.core.maturation.MaturationMath;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Instance state that travels on a removed implant's item and returns with it (Spec 15.1): reinstalling cannot
 * refresh a cooldown or a death save, and maturation resumes where it stopped.
 *
 * @param maturation progress banked per counter; it does not grow outside a body
 * @param cooldownsReadyAt ability and {@code prevent_death} cooldowns as ready-at {@code world_time}
 * @param hotkeys ability ID to its hotkey (Spec 8.3)
 * @param inactiveReasons inactive reasons still running, ending at {@code world_time} ({@code 0} = until removed)
 * @param toggles toggle ability ID to its on state (Spec 8.3)
 */
public record ImplantCarry(
        Map<String, CarriedMaturation> maturation,
        Map<AnatomicaId, Long> cooldownsReadyAt,
        Map<AnatomicaId, Hotkey> hotkeys,
        Map<AnatomicaId, Long> inactiveReasons,
        Map<AnatomicaId, Boolean> toggles
) {
    public static final ImplantCarry EMPTY = new ImplantCarry(Map.of(), Map.of(), Map.of());

    /** Maturation progress outside a body. */
    public record CarriedMaturation(long elapsedTicks, int reachedStage) {
        public CarriedMaturation {
            if (elapsedTicks < 0L) {
                throw new IllegalArgumentException("elapsedTicks must be >= 0");
            }
        }
    }

    public ImplantCarry {
        maturation = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(maturation, "maturation")));
        cooldownsReadyAt = Collections.unmodifiableMap(new LinkedHashMap<>(
                Objects.requireNonNull(cooldownsReadyAt, "cooldownsReadyAt")));
        hotkeys = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(hotkeys, "hotkeys")));
        inactiveReasons = Collections.unmodifiableMap(new LinkedHashMap<>(
                Objects.requireNonNull(inactiveReasons, "inactiveReasons")));
        toggles = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(toggles, "toggles")));
    }

    /** Without inactive reasons and toggles. */
    public ImplantCarry(Map<String, CarriedMaturation> maturation, Map<AnatomicaId, Long> cooldownsReadyAt,
            Map<AnatomicaId, Hotkey> hotkeys) {
        this(maturation, cooldownsReadyAt, hotkeys, Map.of(), Map.of());
    }

    public boolean isEmpty() {
        return equals(EMPTY);
    }

    /**
     * The state {@code inst} carries out of the body at {@code clock}: banked maturation, cooldowns still running,
     * toggles and hotkeys.
     */
    public static ImplantCarry capture(ImplantInstanceRecord inst, AnatomicaDataPack pack, BodyClock clock) {
        Map<String, MaturationDefinition> defs = pack.implant(inst)
                .map(def -> def.maturation()).orElse(Map.of());
        Map<String, CarriedMaturation> maturation = new LinkedHashMap<>();
        for (Map.Entry<String, MaturationRecord> e : inst.maturation().entrySet()) {
            MaturationDefinition def = defs.get(e.getKey());
            long elapsed = def != null ? MaturationMath.elapsed(def, e.getValue(), clock) : e.getValue().elapsedTicks();
            maturation.put(e.getKey(), new CarriedMaturation(elapsed, e.getValue().reachedStage()));
        }
        Map<AnatomicaId, Long> cooldowns = new LinkedHashMap<>();
        inst.abilityCooldowns().forEach((ability, readyAt) -> {
            if (readyAt > clock.worldTime()) {
                cooldowns.put(ability, readyAt);
            }
        });
        return new ImplantCarry(maturation, cooldowns, inst.hotkeys(), running(inst.inactiveReasons(), clock),
                inst.toggles());
    }

    /**
     * The reasons still running at {@code clock}: open ones and those ending later. {@code unpowered} stays behind: it
     * is about the pool of the body the implant was in.
     */
    private static Map<AnatomicaId, Long> running(Map<AnatomicaId, Long> reasons, BodyClock clock) {
        Map<AnatomicaId, Long> out = new LinkedHashMap<>();
        reasons.forEach((reason, until) -> {
            if (!reason.equals(CoreIds.UNPOWERED_REASON) && (until == 0L || until > clock.worldTime())) {
                out.put(reason, until);
            }
        });
        return out;
    }

    /**
     * {@code fresh} with this carry applied at {@code clock}: cooldowns, toggles, hotkeys and still running inactive
     * reasons as carried, and carried maturation re-anchored at now for every counter {@code fresh} already has
     * (counters the definition dropped are ignored).
     */
    public ImplantInstanceRecord applyTo(ImplantInstanceRecord fresh, BodyClock clock) {
        Map<String, MaturationRecord> nextMaturation = new LinkedHashMap<>(fresh.maturation());
        maturation.forEach((counter, carried) -> {
            if (nextMaturation.containsKey(counter)) {
                nextMaturation.put(counter, new MaturationRecord(clock.worldTime(), clock.playTime(),
                        carried.elapsedTicks(), carried.reachedStage()));
            }
        });
        return fresh.toBuilder()
                .inactiveReasons(running(inactiveReasons, clock))
                .maturation(nextMaturation)
                .abilityCooldowns(cooldownsReadyAt)
                .toggles(toggles)
                .hotkeys(hotkeys)
                .build();
    }

    public static JsonObject toJson(ImplantCarry carry) {
        JsonObject obj = new JsonObject();
        if (!carry.maturation().isEmpty()) {
            JsonObject mat = new JsonObject();
            carry.maturation().forEach((counter, m) -> {
                JsonObject mo = new JsonObject();
                mo.addProperty("elapsed_ticks", m.elapsedTicks());
                mo.addProperty("reached_stage", m.reachedStage());
                mat.add(counter, mo);
            });
            obj.add("maturation", mat);
        }
        if (!carry.cooldownsReadyAt().isEmpty()) {
            JsonObject cd = new JsonObject();
            carry.cooldownsReadyAt().forEach((id, readyAt) -> cd.addProperty(id.toString(), readyAt));
            obj.add("cooldowns", cd);
        }
        if (!carry.hotkeys().isEmpty()) {
            obj.add(BodyJsonCodec.HOTKEYS, BodyJsonCodec.hotkeysToJson(carry.hotkeys()));
        }
        if (!carry.inactiveReasons().isEmpty()) {
            JsonObject reasons = new JsonObject();
            carry.inactiveReasons().forEach((reason, until) -> reasons.addProperty(reason.toString(), until));
            obj.add("inactive_reasons", reasons);
        }
        if (!carry.toggles().isEmpty()) {
            JsonObject toggles = new JsonObject();
            carry.toggles().forEach((ability, on) -> toggles.addProperty(ability.toString(), on));
            obj.add("toggles", toggles);
        }
        return obj;
    }

    /**
     * @throws IllegalArgumentException if the JSON is malformed
     */
    public static ImplantCarry fromJson(JsonObject obj) {
        try {
            Map<String, CarriedMaturation> maturation = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : object(obj, "maturation").entrySet()) {
                JsonObject m = e.getValue().getAsJsonObject();
                maturation.put(e.getKey(), new CarriedMaturation(m.get("elapsed_ticks").getAsLong(),
                        m.get("reached_stage").getAsInt()));
            }
            Map<AnatomicaId, Long> cooldowns = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : object(obj, "cooldowns").entrySet()) {
                cooldowns.put(AnatomicaId.parse(e.getKey()), e.getValue().getAsLong());
            }
            Map<AnatomicaId, Long> reasons = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : object(obj, "inactive_reasons").entrySet()) {
                reasons.put(AnatomicaId.parse(e.getKey()), e.getValue().getAsLong());
            }
            Map<AnatomicaId, Boolean> toggles = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : object(obj, "toggles").entrySet()) {
                toggles.put(AnatomicaId.parse(e.getKey()), BodyJsonCodec.flag(e.getValue()));
            }
            return new ImplantCarry(maturation, cooldowns, BodyJsonCodec.hotkeysFromJson(obj), reasons, toggles);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Malformed implant state: " + ex.getMessage(), ex);
        }
    }

    private static JsonObject object(JsonObject obj, String key) {
        return Optional.ofNullable(obj.get(key)).filter(JsonElement::isJsonObject).map(JsonElement::getAsJsonObject)
                .orElseGet(JsonObject::new);
    }
}
