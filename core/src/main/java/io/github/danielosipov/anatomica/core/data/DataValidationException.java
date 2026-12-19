package io.github.danielosipov.anatomica.core.data;

/**
 * Thrown when datapack or model JSON fails validation, naming both the source file and field.
 */
public final class DataValidationException extends RuntimeException {
    private final String sourceFile;
    private final String field;

    public DataValidationException(String sourceFile, String field, String detail) {
        super("Invalid data in '" + sourceFile + "' at field '" + field + "': " + detail);
        this.sourceFile = sourceFile;
        this.field = field;
    }

    public String sourceFile() {
        return sourceFile;
    }

    public String field() {
        return field;
    }
}
