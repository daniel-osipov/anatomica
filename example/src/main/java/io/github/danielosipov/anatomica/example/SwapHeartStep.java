package io.github.danielosipov.anatomica.example;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.danielosipov.anatomica.api.body.BodyParts;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.SlotAddress;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStep;
import io.github.danielosipov.anatomica.api.procedure.ProcedureStepType;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/**
 * Example custom step {@code anatomica_example:swap_heart}: removes the natural heart and installs the single declared
 * input into the torso bay named by {@code params.bay}. Expands into built-in steps only.
 */
final class SwapHeartStep implements ProcedureStepType {
    static final String NEEDS_ONE_HEART = "anatomica_example:needs_one_heart";
    static final String HEART_ALREADY_MISSING = "anatomica_example:heart_already_missing";

    @Override
    public Expansion expand(JsonObject params, BodyView body, List<ItemStack> inputs) {
        JsonElement bay = params.get("bay");
        if (inputs.size() != 1 || bay == null || !bay.isJsonPrimitive()) {
            return Expansion.rejected(NEEDS_ONE_HEART, List.of(Integer.toString(inputs.size())));
        }
        if (body.part(BodyParts.HEART).map(p -> p.isMissing()).orElse(true)) {
            return Expansion.rejected(HEART_ALREADY_MISSING, List.of());
        }
        return Expansion.of(List.of(
                ProcedureStep.remove(BodyParts.HEART),
                ProcedureStep.addExtension(inputs.getFirst(), new SlotAddress.PartSlot(BodyParts.TORSO, bay.getAsString()))));
    }
}
