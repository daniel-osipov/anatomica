package io.github.danielosipov.anatomica.core;

import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import io.github.danielosipov.anatomica.core.data.DatapackSource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** A datapack in memory, with files in the order they were added. */
public final class TestDatapack implements DatapackSource {
    private static final String BODY = "anatomica/body/default.json";

    private final Map<String, Map<AnatomicaId, NamedJson>> files = new LinkedHashMap<>();
    private final Map<String, NamedJson> single = new LinkedHashMap<>();
    private final Map<String, Map<String, NamedJson>> perNamespace = new LinkedHashMap<>();

    private TestDatapack() {}

    public static TestDatapack empty() {
        return new TestDatapack();
    }

    /** With the library's shipped functions and body. */
    public static TestDatapack withBundledBody() {
        return empty().with("anatomica/function", TestFixtures.functions())
                .with(BODY, TestFixtures.bundled("data/anatomica/" + BODY));
    }

    public TestDatapack with(String dir, Map<AnatomicaId, NamedJson> added) {
        files.computeIfAbsent(dir, k -> new LinkedHashMap<>()).putAll(added);
        return this;
    }

    public TestDatapack with(String dir, AnatomicaId id, String json) {
        return with(dir, Map.of(id, TestFixtures.named(id.toString(), json)));
    }

    /** The library's own file {@code path}. */
    public TestDatapack with(String path, NamedJson json) {
        single.put(path, json);
        return this;
    }

    public TestDatapack withPerNamespace(String path, Map<String, NamedJson> byNamespace) {
        perNamespace.put(path, byNamespace);
        return this;
    }

    @Override
    public Map<AnatomicaId, NamedJson> files(String dir) {
        return files.getOrDefault(dir, Map.of());
    }

    @Override
    public Map<AnatomicaId, List<NamedJson>> stacks(String dir) {
        Map<AnatomicaId, List<NamedJson>> out = new LinkedHashMap<>();
        files(dir).forEach((id, json) -> out.put(id, List.of(json)));
        return out;
    }

    @Override
    public Map<String, NamedJson> perNamespace(String path) {
        return perNamespace.getOrDefault(path, Map.of());
    }

    @Override
    public Optional<NamedJson> file(String path) {
        return Optional.ofNullable(single.get(path));
    }
}
