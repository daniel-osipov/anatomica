package io.github.danielosipov.anatomica.core.data;

/**
 * Thrown when persisted body data has an unsupported future storage format version.
 */
public final class UnsupportedStorageVersionException extends RuntimeException {
    private final int foundVersion;

    public UnsupportedStorageVersionException(int foundVersion, int maxSupportedVersion) {
        super("Unsupported Anatomica storage format_version " + foundVersion
                + " (max supported: " + maxSupportedVersion + ")");
        this.foundVersion = foundVersion;
    }

    public int foundVersion() {
        return foundVersion;
    }
}
