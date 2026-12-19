package io.github.danielosipov.anatomica.core;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Pure-Java namespaced identifier matching Minecraft {@code namespace:path} semantics.
 */
public record AnatomicaId(String namespace, String path) implements Comparable<AnatomicaId> {
    private static final Pattern NAMESPACE_PATTERN = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern PATH_PATTERN = Pattern.compile("[a-z0-9/._-]+");

    public AnatomicaId {
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(path, "path");
        if (!NAMESPACE_PATTERN.matcher(namespace).matches()) {
            throw new IllegalArgumentException("Invalid namespace '" + namespace + "'");
        }
        if (!PATH_PATTERN.matcher(path).matches()) {
            throw new IllegalArgumentException("Invalid path '" + path + "'");
        }
    }

    /**
     * Parses a {@code namespace:path} identifier string.
     */
    public static AnatomicaId parse(String raw) {
        Objects.requireNonNull(raw, "raw");
        int colon = raw.indexOf(':');
        if (colon <= 0 || colon == raw.length() - 1 || raw.indexOf(':', colon + 1) >= 0) {
            throw new IllegalArgumentException("Expected '<namespace>:<path>', got '" + raw + "'");
        }
        return new AnatomicaId(raw.substring(0, colon), raw.substring(colon + 1));
    }

    /**
     * Creates an identifier from validated namespace and path segments.
     */
    public static AnatomicaId of(String namespace, String path) {
        return new AnatomicaId(namespace, path);
    }

    @Override
    public int compareTo(AnatomicaId other) {
        int ns = namespace.compareTo(other.namespace);
        return ns != 0 ? ns : path.compareTo(other.path);
    }

    @Override
    public String toString() {
        return namespace + ":" + path;
    }
}
