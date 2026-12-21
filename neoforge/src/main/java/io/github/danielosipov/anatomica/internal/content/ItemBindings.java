package io.github.danielosipov.anatomica.internal.content;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.fml.util.thread.EffectiveSide;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

/**
 * The registered items implant definitions name: which count as an implant without carrying its component
 * ({@code items}, Spec 14.2.1), and which one an implant is ({@code item}).
 * Item tags are bound only after the data reload, so each side's index is built on first use after a change of the data
 * pack or the tags.
 */
public final class ItemBindings {
    private record Index(AnatomicaDataPack pack, Map<Item, ResourceLocation> items) {}

    private static volatile Index server;
    private static volatile Index client;

    private ItemBindings() {}

    /** The implant {@code item} counts as on the calling side, if any. */
    public static Optional<ResourceLocation> implantFor(Item item) {
        return Optional.ofNullable(index(EffectiveSide.get().isClient()).items().get(item));
    }

    /** The registered item an implant's {@code item} names; empty if there is none (reported on reload). */
    public static Optional<Item> item(AnatomicaId id) {
        return BuiltInRegistries.ITEM.getOptional(IdConvert.toMc(id)).filter(item -> item != Items.AIR);
    }

    public static void onTagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED) {
            client = null;
        } else {
            server = build(AnatomicaRuntime.body().serverDataPack(), AnatomicaMod.LOGGER::warn);
        }
    }

    private static Index index(boolean clientSide) {
        AnatomicaDataPack pack = AnatomicaRuntime.body().dataPack(clientSide);
        Index current = clientSide ? client : server;
        if (current == null || current.pack() != pack) {
            current = build(pack, message -> { });
            if (clientSide) {
                client = current;
            } else {
                server = current;
            }
        }
        return current;
    }

    private static Index build(AnatomicaDataPack pack, Consumer<String> warnings) {
        Map<Item, ResourceLocation> items = new IdentityHashMap<>();
        pack.implants().values().stream().filter(def -> !def.items().isEmpty())
                .sorted(Comparator.comparing(def -> def.id().toString()))
                .forEach(def -> def.items().forEach(entry -> {
                    for (Item item : resolve(entry, def.id(), warnings)) {
                        ResourceLocation implant = IdConvert.toMc(def.id());
                        ResourceLocation first = items.putIfAbsent(item, implant);
                        if (first != null && !first.equals(implant)) {
                            warnings.accept("Item '" + BuiltInRegistries.ITEM.getKey(item) + "' is claimed by implants '"
                                    + first + "' and '" + implant + "'; using '" + first + "'");
                        }
                    }
                }));
        pack.implants().values().forEach(def -> Stream.concat(Stream.of(def), def.variants().values().stream())
                .flatMap(variant -> variant.item().stream()).distinct().filter(id -> item(id).isEmpty())
                .forEach(id -> warnings.accept("Implant '" + def.id() + "' names unknown item '" + id
                        + "'; using the generic implant item")));
        return new Index(pack, items);
    }

    private static List<Item> resolve(String entry, AnatomicaId implant, Consumer<String> warnings) {
        if (entry.startsWith("#")) {
            TagKey<Item> tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(entry.substring(1)));
            return BuiltInRegistries.ITEM.getTag(tag)
                    .map(named -> named.stream().map(holder -> holder.value()).toList()).orElse(List.of());
        }
        Optional<Item> item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(entry));
        if (item.isEmpty()) {
            warnings.accept("Implant '" + implant + "' names unknown item '" + entry + "'");
        }
        return item.map(List::of).orElse(List.of());
    }
}
