package io.github.danielosipov.anatomica.api.procedure;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;

/**
 * All messages from validating a procedure.
 *
 * @param messages errors and warnings in step order
 * @param totem whether the patient holds a Totem and what it would do; empty if the patient has no body
 */
public record ValidationResult(List<ValidationMessage> messages, Optional<TotemInfo> totem) {
    /**
     * Copies the message list.
     */
    public ValidationResult {
        messages = List.copyOf(Objects.requireNonNull(messages, "messages"));
        Objects.requireNonNull(totem, "totem");
    }

    /**
     * Creates a result without Totem information.
     *
     * @param messages errors and warnings in step order
     */
    public ValidationResult(List<ValidationMessage> messages) {
        this(messages, Optional.empty());
    }

    /**
     * Returns whether the procedure may start (no errors).
     *
     * @return {@code true} if there are no errors
     */
    public boolean isValid() {
        return messages.stream().noneMatch(ValidationMessage::isError);
    }

    /**
     * Returns the blocking errors.
     *
     * @return immutable list of errors
     */
    public List<ValidationMessage> errors() {
        return messages.stream().filter(ValidationMessage::isError).toList();
    }

    /**
     * Returns the warnings that must be acknowledged when starting.
     *
     * @return immutable list of warnings
     */
    public List<ValidationMessage> warnings() {
        return messages.stream().filter(m -> !m.isError()).toList();
    }

    /**
     * Returns whether a warning says that the patient would die ({@link WarningCodes#FATAL}).
     *
     * @return {@code true} if the result is fatal
     */
    public boolean isFatal() {
        return messages.stream().anyMatch(m -> !m.isError() && m.code().equals(WarningCodes.FATAL));
    }

    /**
     * Returns the functions the patient has now and would not have after the procedure, from the
     * {@code function_lost} warnings. Steps with an error are not counted.
     *
     * @return immutable set of function IDs
     */
    public Set<ResourceLocation> lostFunctions() {
        // A Validate listener may use this code too, and its warnings have no arguments.
        return messages.stream().filter(m -> m.code().equals(WarningCodes.FUNCTION_LOST)).flatMap(m -> m.args().stream().limit(1))
                .map(ResourceLocation::tryParse).filter(Objects::nonNull).collect(Collectors.toUnmodifiableSet());
    }
}
