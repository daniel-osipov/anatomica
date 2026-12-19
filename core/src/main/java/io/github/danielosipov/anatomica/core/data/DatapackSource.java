package io.github.danielosipov.anatomica.core.data;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.BodySchemaJsonLoader.NamedJson;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Where datapack files come from. Directories and paths are relative to {@code data/<namespace>/}. A file that is not
 * readable JSON counts as absent; the source reports it.
 */
public interface DatapackSource {
    /**
     * The winning version of every file below {@code dir}, in load order. {@code <ns>:<dir>/<path>.json} has the ID
     * {@code <ns>:<path>}.
     */
    Map<AnatomicaId, NamedJson> files(String dir);

    /** Every pack's version of every file below {@code dir}, lowest priority pack first. */
    Map<AnatomicaId, List<NamedJson>> stacks(String dir);

    /** The file {@code path} of every namespace that has one, by namespace. */
    Map<String, NamedJson> perNamespace(String path);

    /** The library's own file {@code path}. */
    Optional<NamedJson> file(String path);

    /** The files below {@code dir} as patches, in load order. */
    default List<NamedJson> patches(String dir) {
        return List.copyOf(files(dir).values());
    }
}
