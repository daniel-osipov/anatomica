package io.github.danielosipov.anatomica.api.procedure;

/**
 * Which warnings may stand when a procedure changes a body. Errors always stop it.
 */
public enum WarningPolicy {
    /**
     * Accepts every warning except {@link WarningCodes#FATAL}. Warnings of other mods, such as a surgical risk, are accepted;
     * read them in {@link ProcedureOutcome#validation()}.
     */
    REJECT_FATAL,
    /** Accepts every warning, even if the patient will die. */
    ACCEPT_ALL;

    /**
     * Returns whether {@code result} has no error and no warning that this policy rejects.
     *
     * @param result a validation result
     * @return {@code true} if the procedure may go on
     */
    public boolean accepts(ValidationResult result) {
        return result.isValid() && (this == ACCEPT_ALL || !result.isFatal());
    }
}
