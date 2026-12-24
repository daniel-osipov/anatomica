package io.github.danielosipov.anatomica.core.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.ability.Hotkey;
import io.github.danielosipov.anatomica.core.implant.StoredItem;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import io.github.danielosipov.anatomica.core.body.ImplantKind;
import io.github.danielosipov.anatomica.core.body.MaturationRecord;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartRecord;
import io.github.danielosipov.anatomica.core.body.PoolResourceRecord;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure-Java Storage Format v1 JSON serializer, deserializer, and stepwise migrator (Spec 15.1).
 */
public final class BodyJsonCodec {
    /** Hotkeys of an instance or of the state an item carries. */
    public static final String HOTKEYS = "ability_hotkeys";

    private BodyJsonCodec() {}

    /**
     * Serializes {@code state} into compact Storage Format v1 JSON (omitting empty/default fields).
     */
    public static JsonObject toJson(BodyState state) {
        Objects.requireNonNull(state, "state");
        JsonObject root = new JsonObject();
        root.addProperty("format_version", state.formatVersion());

        if (!state.parts().isEmpty()) {
            JsonObject partsObj = new JsonObject();
            for (Map.Entry<AnatomicaId, PartRecord> entry : state.parts().entrySet()) {
                PartRecord pr = entry.getValue();
                if (!pr.isDefaultNatural()) {
                    partsObj.add(entry.getKey().toString(), partToJson(pr));
                }
            }
            if (!partsObj.isEmpty()) {
                root.add("parts", partsObj);
            }
        }

        if (!state.markers().isEmpty()) {
            root.add("markers", stringMapToJson(state.markers()));
        }

        if (!state.implants().isEmpty()) {
            JsonObject implantsObj = new JsonObject();
            for (Map.Entry<UUID, ImplantInstanceRecord> entry : state.implants().entrySet()) {
                implantsObj.add(entry.getKey().toString(), implantToJson(entry.getValue()));
            }
            root.add("implants", implantsObj);
        }

        if (state.lastProcedureWorldTime() != 0L) {
            root.addProperty("last_procedure_world_time", state.lastProcedureWorldTime());
        }
        if (state.lastProcedurePlayTime() != 0L) {
            root.addProperty("last_procedure_play_time", state.lastProcedurePlayTime());
        }

        if (!state.resources().isEmpty()) {
            JsonObject resObj = new JsonObject();
            for (Map.Entry<AnatomicaId, PoolResourceRecord> entry : state.resources().entrySet()) {
                JsonObject r = new JsonObject();
                r.addProperty("current", entry.getValue().current());
                r.addProperty("last_updated_world_time", entry.getValue().lastUpdatedWorldTime());
                if (entry.getValue().attributeMax() != 0.0) {
                    r.addProperty("attribute_max", entry.getValue().attributeMax());
                }
                resObj.add(entry.getKey().toString(), r);
            }
            root.add("resources", resObj);
        }

        if (!state.graceTimers().isEmpty()) {
            JsonObject timersObj = new JsonObject();
            for (Map.Entry<AnatomicaId, Integer> entry : state.graceTimers().entrySet()) {
                timersObj.addProperty(entry.getKey().toString(), entry.getValue());
            }
            root.add("grace_timers", timersObj);
        }

        return root;
    }

    /**
     * Migrates and parses Storage Format v1 JSON into an immutable {@link BodyState}.
     */
    public static BodyState fromJson(JsonObject json) {
        Objects.requireNonNull(json, "json");
        JsonObject migrated = migrate(json);

        Map<AnatomicaId, PartRecord> parts = new LinkedHashMap<>();
        if (hasNonNull(migrated, "parts")) {
            JsonObject partsObj = requireObject(migrated, "parts");
            for (Map.Entry<String, JsonElement> entry : partsObj.entrySet()) {
                parts.put(
                        AnatomicaId.parse(entry.getKey()),
                        partFromJson(asObject(entry.getValue(), "parts." + entry.getKey()))
                );
            }
        }

        Map<AnatomicaId, String> markers = readStringMap(migrated, "markers");

        Map<UUID, ImplantInstanceRecord> implants = new LinkedHashMap<>();
        if (hasNonNull(migrated, "implants")) {
            JsonObject implantsObj = requireObject(migrated, "implants");
            for (Map.Entry<String, JsonElement> entry : implantsObj.entrySet()) {
                UUID uuid = UUID.fromString(entry.getKey());
                implants.put(uuid, implantFromJson(uuid, asObject(entry.getValue(), "implants." + entry.getKey())));
            }
        }

        long lastWorld = optionalLong(migrated, "last_procedure_world_time", 0L);
        long lastPlay = optionalLong(migrated, "last_procedure_play_time", 0L);

        Map<AnatomicaId, PoolResourceRecord> resources = new LinkedHashMap<>();
        if (hasNonNull(migrated, "resources")) {
            JsonObject resObj = requireObject(migrated, "resources");
            for (Map.Entry<String, JsonElement> entry : resObj.entrySet()) {
                String path = "resources." + entry.getKey();
                JsonObject r = asObject(entry.getValue(), path);
                resources.put(
                        AnatomicaId.parse(entry.getKey()),
                        new PoolResourceRecord(
                                requireDouble(r, "current"),
                                requireLong(r, "last_updated_world_time"),
                                hasNonNull(r, "attribute_max") ? requireDouble(r, "attribute_max") : 0.0
                        )
                );
            }
        }

        Map<AnatomicaId, Integer> graceTimers = new LinkedHashMap<>();
        if (hasNonNull(migrated, "grace_timers")) {
            JsonObject timersObj = requireObject(migrated, "grace_timers");
            for (Map.Entry<String, JsonElement> entry : timersObj.entrySet()) {
                JsonElement val = entry.getValue();
                if (!val.isJsonPrimitive() || !val.getAsJsonPrimitive().isNumber()) {
                    throw new IllegalArgumentException("Expected integer for 'grace_timers." + entry.getKey() + "'");
                }
                graceTimers.put(AnatomicaId.parse(entry.getKey()), val.getAsInt());
            }
        }

        return new BodyState(
                BodyState.FORMAT_VERSION,
                parts,
                markers,
                implants,
                lastWorld,
                lastPlay,
                resources,
                graceTimers
        );
    }

    /**
     * Stepwise storage format migration entrypoint. Rejects versions newer than {@link BodyState#FORMAT_VERSION}.
     */
    public static JsonObject migrate(JsonObject raw) {
        Objects.requireNonNull(raw, "raw");
        int version = optionalInt(raw, "format_version", BodyState.FORMAT_VERSION);
        if (version < 1 || version > BodyState.FORMAT_VERSION) {
            throw new UnsupportedStorageVersionException(version, BodyState.FORMAT_VERSION);
        }
        return raw;
    }

    private static JsonObject partToJson(PartRecord pr) {
        JsonObject obj = new JsonObject();
        obj.addProperty("state", pr.state().wireName());
        if (!(pr.origin() instanceof OriginRecord.Self)) {
            obj.add("origin", originToJson(pr.origin()));
        }
        pr.replacementInstanceId().ifPresent(uuid -> obj.addProperty("replacement_instance_id", uuid.toString()));
        if (!pr.markers().isEmpty()) {
            obj.add("markers", stringMapToJson(pr.markers()));
        }
        return obj;
    }

    private static PartRecord partFromJson(JsonObject obj) {
        CorePartState state = hasNonNull(obj, "state")
                ? CorePartState.fromWire(requireString(obj, "state"))
                : CorePartState.NATURAL;
        OriginRecord origin = hasNonNull(obj, "origin")
                ? originFromJson(requireObject(obj, "origin"))
                : OriginRecord.SELF;
        Optional<UUID> replId = hasNonNull(obj, "replacement_instance_id")
                ? Optional.of(UUID.fromString(requireString(obj, "replacement_instance_id")))
                : Optional.empty();
        Map<AnatomicaId, String> markers = readStringMap(obj, "markers");
        return new PartRecord(state, origin, replId, markers);
    }

    private static JsonObject implantToJson(ImplantInstanceRecord inst) {
        JsonObject obj = new JsonObject();
        obj.addProperty("implant_id", inst.implantId().toString());
        obj.addProperty("kind", inst.kind().wireName());
        obj.addProperty("slot_address", inst.slotAddress());
        inst.origin().ifPresent(origin -> obj.add("origin", originToJson(origin)));
        obj.addProperty("installed_world_time", inst.installedWorldTime());
        obj.addProperty("installed_play_time", inst.installedPlayTime());
        if (inst.disabledUntilWorldTime() != 0L) {
            obj.addProperty("disabled_until_world_time", inst.disabledUntilWorldTime());
        }
        JsonObject reasons = new JsonObject();
        inst.inactiveReasons().forEach((reason, until) -> {
            // A timed disable lives in its legacy field; an open one (0) cannot, as 0 there means "not disabled".
            if (!reason.equals(CoreIds.DISABLED_REASON) || until == 0L) {
                reasons.addProperty(reason.toString(), until);
            }
        });
        if (!reasons.isEmpty()) {
            obj.add("inactive_reasons", reasons);
        }
        if (inst.charge() != 0.0) {
            obj.addProperty("charge", inst.charge());
        }
        if (!inst.maturation().isEmpty()) {
            JsonObject matObj = new JsonObject();
            for (Map.Entry<String, MaturationRecord> entry : inst.maturation().entrySet()) {
                MaturationRecord m = entry.getValue();
                JsonObject mo = new JsonObject();
                mo.addProperty("started_world_time", m.startedWorldTime());
                mo.addProperty("started_play_time", m.startedPlayTime());
                mo.addProperty("elapsed_ticks", m.elapsedTicks());
                mo.addProperty("reached_stage", m.reachedStage());
                matObj.add(entry.getKey(), mo);
            }
            obj.add("maturation", matObj);
        }
        if (!inst.abilityCooldowns().isEmpty()) {
            JsonObject cd = new JsonObject();
            inst.abilityCooldowns().forEach((ability, readyAt) -> cd.addProperty(ability.toString(), readyAt));
            obj.add("ability_cooldowns", cd);
        }
        inst.variant().ifPresent(variant -> obj.addProperty("variant", variant));
        inst.storedItem().ifPresent(item -> obj.add("stored_item", item.json()));
        if (!inst.toggles().isEmpty()) {
            JsonObject toggles = new JsonObject();
            inst.toggles().forEach((ability, on) -> toggles.addProperty(ability.toString(), on));
            obj.add("toggles", toggles);
        }
        if (!inst.hotkeys().isEmpty()) {
            obj.add(HOTKEYS, hotkeysToJson(inst.hotkeys()));
        }
        return obj;
    }

    private static ImplantInstanceRecord implantFromJson(UUID uuid, JsonObject obj) {
        AnatomicaId implantId = AnatomicaId.parse(requireString(obj, "implant_id"));
        ImplantKind kind = ImplantKind.fromWire(requireString(obj, "kind"));
        String slotAddress = requireString(obj, "slot_address");
        Optional<OriginRecord> origin = hasNonNull(obj, "origin")
                ? Optional.of(originFromJson(requireObject(obj, "origin")))
                : Optional.empty();
        long installedWorld = optionalLong(obj, "installed_world_time", 0L);
        long installedPlay = optionalLong(obj, "installed_play_time", 0L);
        Map<AnatomicaId, Long> inactiveReasons = new LinkedHashMap<>();
        long disabledUntil = optionalLong(obj, "disabled_until_world_time", 0L);
        if (disabledUntil > 0L) {
            inactiveReasons.put(CoreIds.DISABLED_REASON, disabledUntil);
        }
        if (hasNonNull(obj, "inactive_reasons")) {
            for (Map.Entry<String, JsonElement> entry : requireObject(obj, "inactive_reasons").entrySet()) {
                AnatomicaId reason = AnatomicaId.parse(entry.getKey());
                inactiveReasons.putIfAbsent(reason, entry.getValue().getAsLong());
            }
        }
        double charge = optionalDouble(obj, "charge", 0.0);

        Map<String, MaturationRecord> maturation = new LinkedHashMap<>();
        if (hasNonNull(obj, "maturation")) {
            JsonObject matObj = requireObject(obj, "maturation");
            for (Map.Entry<String, JsonElement> entry : matObj.entrySet()) {
                JsonObject m = asObject(entry.getValue(), "maturation." + entry.getKey());
                maturation.put(entry.getKey(), new MaturationRecord(
                        optionalLong(m, "started_world_time", 0L),
                        optionalLong(m, "started_play_time", 0L),
                        optionalLong(m, "elapsed_ticks", 0L),
                        optionalInt(m, "reached_stage", 0)
                ));
            }
        }

        Map<AnatomicaId, Long> cooldowns = new LinkedHashMap<>();
        if (hasNonNull(obj, "ability_cooldowns")) {
            for (Map.Entry<String, JsonElement> entry : requireObject(obj, "ability_cooldowns").entrySet()) {
                cooldowns.put(AnatomicaId.parse(entry.getKey()), entry.getValue().getAsLong());
            }
        }

        Optional<StoredItem> storedItem = hasNonNull(obj, "stored_item")
                ? Optional.of(StoredItem.of(obj.get("stored_item")))
                : Optional.empty();

        Map<AnatomicaId, Boolean> toggles = new LinkedHashMap<>();
        if (hasNonNull(obj, "toggles")) {
            for (Map.Entry<String, JsonElement> entry : requireObject(obj, "toggles").entrySet()) {
                toggles.put(AnatomicaId.parse(entry.getKey()), flag(entry.getValue()));
            }
        }

        return ImplantInstanceRecord.builder(uuid, implantId, kind, slotAddress)
                .origin(origin)
                .installedWorldTime(installedWorld)
                .installedPlayTime(installedPlay)
                .inactiveReasons(inactiveReasons)
                .charge(charge)
                .maturation(maturation)
                .abilityCooldowns(cooldowns)
                .storedItem(storedItem)
                .toggles(toggles)
                .hotkeys(hotkeysFromJson(obj))
                .variant(hasNonNull(obj, "variant") ? Optional.of(obj.get("variant").getAsString()) : Optional.empty())
                .build();
    }

    /** Hotkeys keyed by ability ID, each as its {@linkplain Hotkey#toString() name}. */
    public static JsonObject hotkeysToJson(Map<AnatomicaId, Hotkey> hotkeys) {
        JsonObject out = new JsonObject();
        hotkeys.forEach((ability, hotkey) -> out.addProperty(ability.toString(), hotkey.toString()));
        return out;
    }

    /**
     * The {@value #HOTKEYS} of {@code parent}. Entries that name no valid hotkey are ignored: a lost key assignment is
     * no reason to reject a body or an item.
     */
    public static Map<AnatomicaId, Hotkey> hotkeysFromJson(JsonObject parent) {
        Map<AnatomicaId, Hotkey> out = new LinkedHashMap<>();
        if (parent.get(HOTKEYS) instanceof JsonObject hotkeys) {
            hotkeys.entrySet().forEach(entry -> {
                if (entry.getValue() instanceof JsonPrimitive value && value.isString()) {
                    Hotkey.tryParse(value.getAsString())
                            .ifPresent(hotkey -> out.put(AnatomicaId.parse(entry.getKey()), hotkey));
                }
            });
        }
        return out;
    }

    /** Reads a boolean that may have passed through NBT, which stores it as the number 1 or 0. */
    public static boolean flag(JsonElement value) {
        return value instanceof JsonPrimitive primitive && primitive.isNumber()
                ? primitive.getAsInt() != 0
                : value.getAsBoolean();
    }

    public static JsonObject originToJson(OriginRecord origin) {
        JsonObject obj = new JsonObject();
        switch (origin) {
            case OriginRecord.Self() -> obj.addProperty("kind", "self");
            case OriginRecord.Player(var uuid, var name) -> {
                obj.addProperty("kind", "player");
                obj.addProperty("uuid", uuid.toString());
                name.ifPresent(n -> obj.addProperty("name", n));
            }
            case OriginRecord.Mob(var entityTypeId) -> {
                obj.addProperty("kind", "mob");
                obj.addProperty("entity_type", entityTypeId.toString());
            }
        }
        return obj;
    }

    public static OriginRecord originFromJson(JsonObject obj) {
        String kind = requireString(obj, "kind");
        return switch (kind) {
            case "self" -> OriginRecord.SELF;
            case "player" -> new OriginRecord.Player(
                    UUID.fromString(requireString(obj, "uuid")),
                    hasNonNull(obj, "name") ? Optional.of(requireString(obj, "name")) : Optional.empty()
            );
            case "mob" -> new OriginRecord.Mob(AnatomicaId.parse(requireString(obj, "entity_type")));
            default -> throw new IllegalArgumentException("Unknown origin kind '" + kind + "'");
        };
    }

    private static JsonObject stringMapToJson(Map<AnatomicaId, String> map) {
        JsonObject obj = new JsonObject();
        for (Map.Entry<AnatomicaId, String> entry : map.entrySet()) {
            obj.addProperty(entry.getKey().toString(), entry.getValue());
        }
        return obj;
    }

    private static Map<AnatomicaId, String> readStringMap(JsonObject parent, String key) {
        if (!hasNonNull(parent, key)) {
            return Map.of();
        }
        JsonObject obj = requireObject(parent, key);
        Map<AnatomicaId, String> map = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            JsonElement val = entry.getValue();
            if (!val.isJsonPrimitive() || !val.getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException("Expected string value for '" + key + "." + entry.getKey() + "'");
            }
            map.put(AnatomicaId.parse(entry.getKey()), val.getAsString());
        }
        return map;
    }

    private static boolean hasNonNull(JsonObject obj, String key) {
        return obj.has(key) && !obj.get(key).isJsonNull();
    }

    private static JsonObject asObject(JsonElement el, String field) {
        if (el == null || !el.isJsonObject()) {
            throw new IllegalArgumentException("Expected JSON object for '" + field + "'");
        }
        return el.getAsJsonObject();
    }

    private static JsonObject requireObject(JsonObject obj, String key) {
        return asObject(obj.get(key), key);
    }

    private static String requireString(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Missing or non-string field '" + key + "'");
        }
        return el.getAsString();
    }

    private static long requireLong(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Missing or non-numeric field '" + key + "'");
        }
        return el.getAsLong();
    }

    private static long optionalLong(JsonObject obj, String key, long fallback) {
        return hasNonNull(obj, key) ? requireLong(obj, key) : fallback;
    }

    private static int optionalInt(JsonObject obj, String key, int fallback) {
        if (!hasNonNull(obj, key)) {
            return fallback;
        }
        JsonElement el = obj.get(key);
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected integer for '" + key + "'");
        }
        return el.getAsInt();
    }

    private static double requireDouble(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Missing or non-numeric field '" + key + "'");
        }
        return el.getAsDouble();
    }

    private static double optionalDouble(JsonObject obj, String key, double fallback) {
        return hasNonNull(obj, key) ? requireDouble(obj, key) : fallback;
    }
}
