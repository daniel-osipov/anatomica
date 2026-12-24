package io.github.danielosipov.anatomica.api.procedure;

/**
 * The {@linkplain ValidationMessage#code() codes} of Anatomica's own warnings. Mods add warnings with codes of their own
 * ({@link ProcedureEvent.Validate}), and may use these codes too.
 */
public final class WarningCodes {
    /** The result activates a vital deficit, such as no heart: the patient dies. */
    public static final String FATAL = "fatal";
    /** The final body no longer has a function; see {@link ValidationResult#lostFunctions()}. */
    public static final String FUNCTION_LOST = "function_lost";
    /** An extension leaves with the part or implant it sits on. */
    public static final String CASCADE_REMOVAL = "cascade_removal";
    /** The final body uses more of a resource than it has. */
    public static final String RESOURCE_OVERFLOW = "resource_overflow";

    private WarningCodes() {}
}
