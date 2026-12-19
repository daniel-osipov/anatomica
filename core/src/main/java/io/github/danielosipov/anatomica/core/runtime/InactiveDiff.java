package io.github.danielosipov.anatomica.core.runtime;

import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.CoreIds;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.core.body.ImplantInstanceRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Which implants went inactive or active again between two states of a body, for HUD notifications (Spec 13). */
public final class InactiveDiff {
    private InactiveDiff() {}

    /**
     * An instance whose activity changed.
     *
     * @param reason why it is inactive now ({@code unpowered} first if it has several reasons); empty if active again
     */
    public record Change(UUID instanceId, Optional<AnatomicaId> reason) {}

    /** Changes of the instances both states have, in installation order. */
    public static List<Change> between(BodyState before, BodyState after) {
        List<Change> out = new ArrayList<>();
        for (ImplantInstanceRecord inst : after.implants().values()) {
            ImplantInstanceRecord old = before.implants().get(inst.instanceId());
            if (old == null || old.inactive() == inst.inactive()) {
                continue;
            }
            Optional<AnatomicaId> reason = inst.inactiveReasons().containsKey(CoreIds.UNPOWERED_REASON)
                    ? Optional.of(CoreIds.UNPOWERED_REASON) : inst.inactiveReasons().keySet().stream().findFirst();
            out.add(new Change(inst.instanceId(), reason));
        }
        return out;
    }
}
