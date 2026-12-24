package io.github.danielosipov.anatomica.core.effect;

import static io.github.danielosipov.anatomica.core.effect.EffectJson.partSlot;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.data.JsonFields;
import java.util.List;
import java.util.Optional;

/** Parses the {@code anatomica:procedure} action (Spec 7.7). */
final class SurgeryParser {
    private SurgeryParser() {}

    static EffectAction.Procedure parse(JsonFields f) {
        List<SurgeryStep> steps = f.objectList("steps").stream().map(SurgeryParser::step).toList();
        if (steps.isEmpty()) {
            throw f.error("steps", "Expected a non-empty array of steps");
        }
        return new EffectAction.Procedure(steps, f.bool("allow_fatal", false),
                f.choice("sink", EffectAction.Sink.DROP, EffectAction.Sink.values(),
                        EffectAction.Sink::wireName));
    }

    private static SurgeryStep step(JsonFields f) {
        String type = f.string("type", "");
        return switch (type) {
            case "remove" -> new SurgeryStep.Remove(f.id("part"));
            case "install" -> new SurgeryStep.Install(f.id("part"),
                    partInput(f));
            case "replace" -> new SurgeryStep.Replace(f.id("part"),
                    partInput(f));
            case "add_extension" -> new SurgeryStep.AddExtension(partSlot(f), implant(f));
            case "remove_extension" -> f.string("slot", "").equals("self")
                    ? new SurgeryStep.RemoveSelf() : new SurgeryStep.RemoveExtension(partSlot(f));
            case "add_marker" -> new SurgeryStep.AddMarker(f.id("marker"),
                    f.optionalId("part"), f.string("payload", ""));
            case "remove_marker" -> new SurgeryStep.RemoveMarker(f.id("marker"),
                    f.optionalId("part"));
            default -> throw f.error("type", "Unknown or unsupported step type '" + type
                    + "'; expected remove, install, replace, add_extension, remove_extension, add_marker or remove_marker");
        };
    }

    /** Either {@code "implant"} or {@code "natural": true}, so a misspelled key never grows a natural part. */
    private static Optional<SurgeryStep.ImplantInput> partInput(JsonFields f) {
        boolean natural = f.bool("natural", false);
        if (natural == f.has("implant")) {
            throw f.error("Expected either \"implant\" or \"natural\": true");
        }
        if (natural) {
            if (f.has("variant")) {
                throw f.error("variant", "Only implants have variants");
            }
            return Optional.empty();
        }
        return Optional.of(implant(f));
    }

    private static SurgeryStep.ImplantInput implant(JsonFields f) {
        AnatomicaId id = f.id("implant");
        return new SurgeryStep.ImplantInput(id, f.optionalString("variant"));
    }
}
