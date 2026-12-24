package io.github.danielosipov.anatomica.internal.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.BodySide;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.VisibleImplantAppearance;
import io.github.danielosipov.anatomica.core.body.VisiblePartAppearance;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.data.BodyJsonCodec;
import io.github.danielosipov.anatomica.core.data.ClientDataPack;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Bounded, zero-per-packet-allocation {@link StreamCodec}s for Anatomica S-&gt;C sync payloads.
 */
public final class BodyStreamCodecs {
    private static final int MAX_STREAM_COLLECTION_SIZE = 4096;
    private static final int MAX_INITIAL_CAPACITY = 64;
    private static final int MAX_BODY_JSON_LENGTH = 262_144;

    private BodyStreamCodecs() {}

    private static int readBoundedSize(ByteBuf buf, String kind) {
        int size = ByteBufCodecs.VAR_INT.decode(buf);
        if (size < 0 || size > MAX_STREAM_COLLECTION_SIZE) {
            throw new IllegalArgumentException(
                    "Invalid stream " + kind + " size " + size + " (max " + MAX_STREAM_COLLECTION_SIZE + ")");
        }
        return size;
    }

    private static <E extends Enum<E>> E decodeEnum(ByteBuf buf, E[] values, String name) {
        int ordinal = ByteBufCodecs.VAR_INT.decode(buf);
        if (ordinal < 0 || ordinal >= values.length) {
            throw new IllegalArgumentException("Invalid " + name + " ordinal: " + ordinal);
        }
        return values[ordinal];
    }

    private static <E extends Enum<E>> StreamCodec<ByteBuf, E> enumStreamCodec(E[] values, String name) {
        return new StreamCodec<>() {
            @Override
            public E decode(ByteBuf buf) {
                return decodeEnum(buf, values, name);
            }

            @Override
            public void encode(ByteBuf buf, E value) {
                ByteBufCodecs.VAR_INT.encode(buf, value.ordinal());
            }
        };
    }

    private static <K, V> StreamCodec<ByteBuf, Map<K, V>> mapStreamCodec(
            StreamCodec<ByteBuf, K> keyCodec,
            StreamCodec<ByteBuf, V> valueCodec
    ) {
        return new StreamCodec<>() {
            @Override
            public Map<K, V> decode(ByteBuf buf) {
                int size = readBoundedSize(buf, "map");
                Map<K, V> map = new LinkedHashMap<>(Math.min(size, MAX_INITIAL_CAPACITY));
                for (int i = 0; i < size; i++) {
                    map.put(keyCodec.decode(buf), valueCodec.decode(buf));
                }
                return map;
            }

            @Override
            public void encode(ByteBuf buf, Map<K, V> value) {
                ByteBufCodecs.VAR_INT.encode(buf, value.size());
                for (Map.Entry<K, V> entry : value.entrySet()) {
                    keyCodec.encode(buf, entry.getKey());
                    valueCodec.encode(buf, entry.getValue());
                }
            }
        };
    }

    private static <T> StreamCodec<ByteBuf, List<T>> listStreamCodec(StreamCodec<ByteBuf, T> elementCodec) {
        return new StreamCodec<>() {
            @Override
            public List<T> decode(ByteBuf buf) {
                int size = readBoundedSize(buf, "list");
                List<T> list = new ArrayList<>(Math.min(size, MAX_INITIAL_CAPACITY));
                for (int i = 0; i < size; i++) {
                    list.add(elementCodec.decode(buf));
                }
                return list;
            }

            @Override
            public void encode(ByteBuf buf, List<T> value) {
                ByteBufCodecs.VAR_INT.encode(buf, value.size());
                for (T elem : value) {
                    elementCodec.encode(buf, elem);
                }
            }
        };
    }

    public static final StreamCodec<ByteBuf, AnatomicaId> ANATOMICA_ID_STREAM_CODEC =
            ByteBufCodecs.STRING_UTF8.map(AnatomicaId::parse, AnatomicaId::toString);

    private static final StreamCodec<ByteBuf, Optional<String>> OPTIONAL_STRING_CODEC =
            ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8);

    private static final StreamCodec<ByteBuf, Optional<AnatomicaId>> OPTIONAL_ID_CODEC =
            ByteBufCodecs.optional(ANATOMICA_ID_STREAM_CODEC);

    private static final StreamCodec<ByteBuf, UUID> UUID_STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, UUID::getMostSignificantBits,
            ByteBufCodecs.VAR_LONG, UUID::getLeastSignificantBits,
            UUID::new
    );

    private static final StreamCodec<ByteBuf, CorePartState> PART_STATE_STREAM_CODEC =
            enumStreamCodec(CorePartState.values(), "CorePartState");

    private static final StreamCodec<ByteBuf, OriginRecord> ORIGIN_STREAM_CODEC = new StreamCodec<>() {
        @Override
        public OriginRecord decode(ByteBuf buf) {
            byte tag = buf.readByte();
            return switch (tag) {
                case 0 -> OriginRecord.SELF;
                case 1 -> new OriginRecord.Player(
                        UUID_STREAM_CODEC.decode(buf),
                        OPTIONAL_STRING_CODEC.decode(buf)
                );
                case 2 -> new OriginRecord.Mob(ANATOMICA_ID_STREAM_CODEC.decode(buf));
                default -> throw new IllegalStateException("Unknown origin tag " + tag);
            };
        }

        @Override
        public void encode(ByteBuf buf, OriginRecord value) {
            switch (value) {
                case OriginRecord.Self ignored -> buf.writeByte(0);
                case OriginRecord.Player(var uuid, var name) -> {
                    buf.writeByte(1);
                    UUID_STREAM_CODEC.encode(buf, uuid);
                    OPTIONAL_STRING_CODEC.encode(buf, name);
                }
                case OriginRecord.Mob(var entityTypeId) -> {
                    buf.writeByte(2);
                    ANATOMICA_ID_STREAM_CODEC.encode(buf, entityTypeId);
                }
            }
        }
    };

    private static final StreamCodec<ByteBuf, VisiblePartAppearance> VISIBLE_PART_STREAM_CODEC = StreamCodec.composite(
            PART_STATE_STREAM_CODEC, VisiblePartAppearance::state,
            ORIGIN_STREAM_CODEC, VisiblePartAppearance::origin,
            OPTIONAL_ID_CODEC, VisiblePartAppearance::replacementId,
            OPTIONAL_STRING_CODEC, VisiblePartAppearance::replacementVariant,
            VisiblePartAppearance::new
    );

    private static final StreamCodec<ByteBuf, BodySide> BODY_SIDE_CODEC = enumStreamCodec(BodySide.values(), "BodySide");

    private static final StreamCodec<ByteBuf, VisibleImplantAppearance> VISIBLE_IMPLANT_STREAM_CODEC =
            StreamCodec.composite(
                    ANATOMICA_ID_STREAM_CODEC, VisibleImplantAppearance::implantId,
                    OPTIONAL_STRING_CODEC, VisibleImplantAppearance::variant,
                    ANATOMICA_ID_STREAM_CODEC, VisibleImplantAppearance::hostPartId,
                    OPTIONAL_STRING_CODEC, VisibleImplantAppearance::slotId,
                    BODY_SIDE_CODEC, VisibleImplantAppearance::side,
                    ByteBufCodecs.BOOL, VisibleImplantAppearance::inactive,
                    VisibleImplantAppearance::new
            );

    public static final StreamCodec<ByteBuf, BodyAppearance> BODY_APPEARANCE_STREAM_CODEC = StreamCodec.composite(
            mapStreamCodec(ANATOMICA_ID_STREAM_CODEC, VISIBLE_PART_STREAM_CODEC),
            BodyAppearance::visibleParts,
            ByteBufCodecs.BOOL,
            BodyAppearance::legless,
            listStreamCodec(VISIBLE_IMPLANT_STREAM_CODEC),
            BodyAppearance::visibleImplants,
            ByteBufCodecs.BOOL,
            BodyAppearance::skinless,
            ByteBufCodecs.BOOL,
            BodyAppearance::lowered,
            BodyAppearance::new
    );

    private static final StreamCodec<ByteBuf, String> BOUNDED_BODY_JSON_CODEC =
            ByteBufCodecs.stringUtf8(MAX_BODY_JSON_LENGTH);

    public static final StreamCodec<ByteBuf, BodyState> BODY_STATE_STREAM_CODEC = new StreamCodec<>() {
        @Override
        public BodyState decode(ByteBuf buf) {
            String raw = BOUNDED_BODY_JSON_CODEC.decode(buf);
            final JsonElement parsed;
            try {
                parsed = JsonParser.parseString(raw);
            } catch (JsonParseException ex) {
                throw new IllegalArgumentException("Malformed BodyState wire JSON: " + ex.getMessage(), ex);
            }
            if (!parsed.isJsonObject()) {
                throw new IllegalArgumentException("Expected JSON object for BodyState wire payload");
            }
            return BodyJsonCodec.fromJson(parsed.getAsJsonObject());
        }

        @Override
        public void encode(ByteBuf buf, BodyState value) {
            // Clients never need stored source items, and item data could exceed the bound (Spec 15.1).
            String json = BodyJsonCodec.toJson(value.withoutStoredItems()).toString();
            if (json.length() > MAX_BODY_JSON_LENGTH) {
                // Item data can grow a body past the bound. Throwing here would disconnect its owner at every login.
                AnatomicaMod.LOGGER.error("Body too large to sync ({} characters, max {}); the client gets an empty one",
                        json.length(), MAX_BODY_JSON_LENGTH);
                json = BodyJsonCodec.toJson(BodyState.empty()).toString();
            }
            BOUNDED_BODY_JSON_CODEC.encode(buf, json);
        }
    };

    /** Per-entry bound of the data pack projection (the former bound of one model config or one implant's effects). */
    private static final int MAX_DATAPACK_ENTRY_JSON_LENGTH = 262_144;

    private static final StreamCodec<ByteBuf, Map<String, String>> DATAPACK_ENTRIES_CODEC = mapStreamCodec(
            ByteBufCodecs.STRING_UTF8, ByteBufCodecs.stringUtf8(MAX_DATAPACK_ENTRY_JSON_LENGTH));

    /**
     * The data pack travels as its {@link ClientDataPack client projection}, one bounded JSON document per entry, and
     * is parsed again by the core loaders. Unparsable implants and deficit rules are dropped with a warning.
     */
    public static final StreamCodec<ByteBuf, AnatomicaDataPack> DATAPACK_STREAM_CODEC = new StreamCodec<>() {
        @Override
        public AnatomicaDataPack decode(ByteBuf buf) {
            Map<String, JsonElement> entries = new LinkedHashMap<>();
            DATAPACK_ENTRIES_CODEC.decode(buf).forEach((key, json) -> {
                try {
                    entries.put(key, JsonParser.parseString(json));
                } catch (JsonParseException ex) {
                    throw new IllegalArgumentException("Malformed synced data pack entry '" + key + "'", ex);
                }
            });
            return ClientDataPack.fromEntries(entries, warning -> AnatomicaMod.LOGGER.warn("{}", warning));
        }

        @Override
        public void encode(ByteBuf buf, AnatomicaDataPack value) {
            Map<String, String> raw = new LinkedHashMap<>();
            ClientDataPack.entries(value).forEach((key, json) -> raw.put(key, json.toString()));
            DATAPACK_ENTRIES_CODEC.encode(buf, raw);
        }
    };
}
