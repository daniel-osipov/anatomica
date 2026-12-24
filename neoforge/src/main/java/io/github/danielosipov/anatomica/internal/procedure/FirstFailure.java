package io.github.danielosipov.anatomica.internal.procedure;

/** Runs steps that must all be attempted, and keeps the first exception with later ones suppressed. */
final class FirstFailure {
    private RuntimeException failure;

    void attempt(Runnable step) {
        try {
            step.run();
        } catch (RuntimeException ex) {
            if (failure == null) {
                failure = ex;
            } else if (failure != ex) {
                failure.addSuppressed(ex);
            }
        }
    }

    void rethrow() {
        if (failure != null) {
            throw failure;
        }
    }
}
