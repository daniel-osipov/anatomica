package io.github.danielosipov.anatomica.internal.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Per-world server settings ({@code serverconfig/anatomica-server.toml}). Gameplay tuning stays in datapacks; this
 * only covers what server operators allow.
 */
public final class AnatomicaServerConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ALLOW_SELF_TERMINATION;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("commands");
        ALLOW_SELF_TERMINATION = builder
                .comment("Allow every player to use /anatomica die (Spec 19.1).")
                .translation("anatomica.configuration.allow_self_termination")
                .define("allow_self_termination", true);
        builder.pop();
        SPEC = builder.build();
    }

    private AnatomicaServerConfig() {}
}
