package io.github.danielosipov.anatomica.core.implant;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.DataValidationException;
import io.github.danielosipov.anatomica.core.data.JsonFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Implant tag files (Spec 5.2): {@code data/<ns>/tags/anatomica/implant/<tag>.json} in the Vanilla tag format
 * ({@code values}, {@code replace}, {@code #tag} references, optional entries) plus NeoForge's {@code remove}. Unlike
 * Vanilla, a missing entry only warns: one removed mod must not void a modpack's whole tag.
 */
public final class ImplantTagFiles {
    private static final String VALUES = "values";
    private static final String REMOVE = "remove";
    private static final String REPLACE = "replace";

    private ImplantTagFiles() {}

    /** One entry of a tag; {@code id} names a tag if {@code tag}. */
    private record Entry(AnatomicaId id, boolean tag) {}

    /**
     * @param files each tag's files, lowest priority pack first
     * @param inline every known implant with the tags of its own definition; a {@code #tag} reference includes them
     * @return the tags the files add, per implant; implants without any are absent
     */
    public static Map<AnatomicaId, Set<AnatomicaId>> resolve(Map<AnatomicaId, List<NamedJson>> files,
            Map<AnatomicaId, Set<AnatomicaId>> inline, Consumer<String> warnings) {
        Objects.requireNonNull(files, "files");
        Objects.requireNonNull(inline, "inline");
        Objects.requireNonNull(warnings, "warnings");
        Map<AnatomicaId, Map<Entry, Boolean>> tags = new TreeMap<>(Comparator.comparing(AnatomicaId::toString));
        files.forEach((tag, stack) -> tags.put(tag, entries(stack, warnings)));

        Map<AnatomicaId, Set<AnatomicaId>> out = new LinkedHashMap<>();
        for (AnatomicaId tag : tags.keySet()) {
            Set<AnatomicaId> members = new LinkedHashSet<>();
            collect(tag, tags, inline, members, new LinkedHashSet<>(), warnings);
            for (AnatomicaId implant : members) {
                if (!inline.get(implant).contains(tag)) {
                    out.computeIfAbsent(implant, k -> new LinkedHashSet<>()).add(tag);
                }
            }
        }
        return out;
    }

    /** A tag's entries mapped to whether they are required. A file that does not parse is skipped. */
    private static Map<Entry, Boolean> entries(List<NamedJson> stack, Consumer<String> warnings) {
        Map<Entry, Boolean> out = new LinkedHashMap<>();
        for (NamedJson file : stack) {
            try {
                Map<Entry, Boolean> values = parse(file, VALUES);
                Map<Entry, Boolean> removed = file.json().has(REMOVE) ? parse(file, REMOVE) : Map.of();
                JsonElement replace = file.json().get(REPLACE);
                if (replace != null && replace.isJsonPrimitive() && replace.getAsBoolean()) {
                    out.clear();
                }
                out.putAll(values);
                removed.keySet().forEach(out::remove);
            } catch (DataValidationException ex) {
                warnings.accept("Skipping implant tag file: " + ex.getMessage());
            }
        }
        return out;
    }

    private static Map<Entry, Boolean> parse(NamedJson file, String key) {
        String src = file.sourceName();
        if (!(file.json().get(key) instanceof JsonArray array)) {
            throw new DataValidationException(src, key, "Expected array of implant IDs and #tags");
        }
        Map<Entry, Boolean> out = new LinkedHashMap<>();
        List<JsonElement> list = new ArrayList<>();
        array.forEach(list::add);
        for (int i = 0; i < list.size(); i++) {
            String field = key + "[" + i + "]";
            JsonElement el = list.get(i);
            boolean required = true;
            if (el instanceof JsonObject obj) {
                JsonElement req = obj.get("required");
                required = req == null || !req.isJsonPrimitive() || req.getAsBoolean();
                el = obj.get("id");
            }
            if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
                throw new DataValidationException(src, field, "Expected an implant ID or #tag");
            }
            String raw = el.getAsString();
            boolean tag = raw.startsWith("#");
            out.put(new Entry(JsonFields.parseId(src, field, tag ? raw.substring(1) : raw), tag), required);
        }
        return out;
    }

    private static void collect(AnatomicaId tag, Map<AnatomicaId, Map<Entry, Boolean>> tags,
            Map<AnatomicaId, Set<AnatomicaId>> inline, Set<AnatomicaId> members, Set<AnatomicaId> visited,
            Consumer<String> warnings) {
        visited.add(tag);
        boolean root = visited.iterator().next().equals(tag); // each tag reports its own entries once
        inline.forEach((implant, own) -> {
            if (own.contains(tag)) {
                members.add(implant);
            }
        });
        tags.getOrDefault(tag, Map.of()).forEach((entry, required) -> {
            if (!entry.tag()) {
                if (inline.containsKey(entry.id())) {
                    members.add(entry.id());
                } else if (required && root) {
                    warnings.accept("Implant tag '" + tag + "' names unknown implant '" + entry.id() + "'");
                }
                return;
            }
            boolean known = tags.containsKey(entry.id())
                    || inline.values().stream().anyMatch(own -> own.contains(entry.id()));
            if (visited.contains(entry.id())) {
                if (entry.id().equals(visited.iterator().next())) {
                    warnings.accept("Implant tag '" + tag + "' is part of a cycle through '#" + entry.id() + "'");
                }
            } else if (known) {
                collect(entry.id(), tags, inline, members, visited, warnings);
            } else if (required && root) {
                warnings.accept("Implant tag '" + tag + "' names unknown tag '#" + entry.id() + "'");
            }
        });
    }
}
