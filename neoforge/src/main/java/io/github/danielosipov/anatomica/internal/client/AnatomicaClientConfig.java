package io.github.danielosipov.anatomica.internal.client;

import io.github.danielosipov.anatomica.core.hud.HudPlacement;
import io.github.danielosipov.anatomica.internal.client.ability.RadialMenu;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Client preferences ({@code anatomica-client.toml}). Gameplay tuning stays in datapacks; this only covers display.
 */
public final class AnatomicaClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue NOTIFY_INACTIVE;
    public static final ModConfigSpec.EnumValue<RadialMenu.Mode> RADIAL_MODE;
    public static final ModConfigSpec.IntValue RADIAL_ENTRIES_PER_PAGE;
    public static final ModConfigSpec.EnumValue<HearingMode> HEARING_MODE;
    public static final ModConfigSpec.BooleanValue AUTO_MAIN_ARM;
    public static final ModConfigSpec.BooleanValue GRACE_VIGNETTE;
    public static final ModConfigSpec.BooleanValue RENDER_FOREIGN_SKINS;
    public static final ModConfigSpec.BooleanValue RENDER_ATTACHMENTS;
    public static final ModConfigSpec.BooleanValue HUD_ENABLED;
    public static final ModConfigSpec.EnumValue<HudPlacement.Anchor> HUD_ANCHOR;
    public static final ModConfigSpec.IntValue HUD_OFFSET_X;
    public static final ModConfigSpec.IntValue HUD_OFFSET_Y;

    /** How sound is rendered with one ear missing (Spec 9.6). */
    public enum HearingMode {
        /** Sounds from the missing side are heard mirrored on the other side. */
        ONE_SIDED,
        /** Every sound comes from straight ahead. */
        MONO
    }

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("radial");
        RADIAL_MODE = builder
                .comment("HOLD opens the ability menu while its key is held and uses the entry under the pointer on release."
                        + " TOGGLE opens and closes it with one press each.")
                .translation("anatomica.configuration.radial_mode")
                .defineEnum("mode", RadialMenu.Mode.HOLD);
        RADIAL_ENTRIES_PER_PAGE = builder
                .comment("How many abilities one page of the menu shows; the mouse wheel turns pages.")
                .translation("anatomica.configuration.radial_entries_per_page")
                .defineInRange("entries_per_page", 8, 2, 16);
        builder.pop();
        builder.push("deficits");
        HEARING_MODE = builder
                .comment("How sound plays with one ear missing: ONE_SIDED or MONO.")
                .translation("anatomica.configuration.hearing_mode")
                .defineEnum("hearing_mode", HearingMode.ONE_SIDED);
        AUTO_MAIN_ARM = builder
                .comment("Swap the main arm to the remaining hand when one hand is missing.")
                .translation("anatomica.configuration.auto_main_arm")
                .define("auto_main_arm", true);
        GRACE_VIGNETTE = builder
                .comment("Show a pulsing red vignette while a vital grace timer runs.")
                .translation("anatomica.configuration.grace_vignette")
                .define("grace_vignette", true);
        builder.pop();
        builder.push("rendering");
        RENDER_FOREIGN_SKINS = builder
                .comment("Draw transplanted limbs with their original owner's skin instead of the wearer's.")
                .translation("anatomica.configuration.render_foreign_skins")
                .define("render_foreign_skins", true);
        RENDER_ATTACHMENTS = builder
                .comment("Draw the JSON cuboids of visible implants. Mod render layers are not affected.")
                .translation("anatomica.configuration.render_attachments")
                .define("render_attachments", true);
        builder.pop();
        builder.push("hud");
        HUD_ENABLED = builder
                .comment("Show abilities with a hotkey, resource bars and notifications on screen.")
                .translation("anatomica.configuration.hud_enabled")
                .define("enabled", true);
        HUD_ANCHOR = builder
                .comment("Screen corner of the HUD: TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT or BOTTOM_RIGHT.")
                .translation("anatomica.configuration.hud_anchor")
                .defineEnum("anchor", HudPlacement.Anchor.TOP_LEFT);
        HUD_OFFSET_X = builder
                .comment("Horizontal distance from the anchored corner, in GUI pixels.")
                .translation("anatomica.configuration.hud_offset_x")
                .defineInRange("offset_x", 4, 0, Integer.MAX_VALUE);
        HUD_OFFSET_Y = builder
                .comment("Vertical distance from the anchored corner, in GUI pixels.")
                .translation("anatomica.configuration.hud_offset_y")
                .defineInRange("offset_y", 4, 0, Integer.MAX_VALUE);
        NOTIFY_INACTIVE = builder
                .comment("Show a message when one of your implants stops working or works again.")
                .translation("anatomica.configuration.notify_inactive")
                .define("notify_inactive", true);
        builder.pop();
        SPEC = builder.build();
    }

    private AnatomicaClientConfig() {}
}
