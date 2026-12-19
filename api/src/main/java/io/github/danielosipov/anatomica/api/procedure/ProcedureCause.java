package io.github.danielosipov.anatomica.api.procedure;

import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

/**
 * Why a procedure runs, so that listeners can tell surgery from dismemberment. Mods may use their own IDs.
 *
 * @param id the cause ID
 */
public record ProcedureCause(ResourceLocation id) {
    private static final String NS = "anatomica";

    /** A procedure performed on the patient, by hand or by a machine. The default. */
    public static final ProcedureCause SURGERY = of("surgery");
    /** A wound: something cut, tore or shot a part off. */
    public static final ProcedureCause INJURY = of("injury");
    /** An implant effect or ability, including the {@code anatomica:procedure} action. */
    public static final ProcedureCause EFFECT = of("effect");
    /** An operator command. */
    public static final ProcedureCause COMMAND = of("command");

    /**
     * Validates record invariants.
     */
    public ProcedureCause {
        Objects.requireNonNull(id, "id");
    }

    private static ProcedureCause of(String path) {
        return new ProcedureCause(ResourceLocation.fromNamespaceAndPath(NS, path));
    }
}
