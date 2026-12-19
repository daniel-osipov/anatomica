package io.github.danielosipov.anatomica.api.body;

import net.minecraft.resources.ResourceLocation;

/**
 * Built-in inactive reasons of implant instances (Spec 8.4). An instance is inactive while at least one reason applies;
 * mods may add any other {@link ResourceLocation} as a reason through
 * {@link io.github.danielosipov.anatomica.api.runtime.RuntimeService#addInactiveReason}.
 */
public final class InactiveReasons {
    /** A temporary disable, for example an EMP hit; set by {@code disable} actions and the runtime service. */
    public static final ResourceLocation DISABLED = ResourceLocation.fromNamespaceAndPath("anatomica", "disabled");
    /** Not enough power for upkeep; managed by the library and never set through the API. */
    public static final ResourceLocation UNPOWERED = ResourceLocation.fromNamespaceAndPath("anatomica", "unpowered");
    /**
     * A toggle ability is off. It applies only to the effects the toggle controls, never to the whole instance, so it
     * never appears in {@link ImplantInstance#inactiveReasons()}; managed by the library.
     */
    public static final ResourceLocation TOGGLED_OFF = ResourceLocation.fromNamespaceAndPath("anatomica", "toggled_off");

    private InactiveReasons() {}

    /**
     * Returns whether {@code reason} is managed by the library and cannot be added or removed through the API.
     *
     * @param reason the reason
     * @return {@code true} for {@link #UNPOWERED} and {@link #TOGGLED_OFF}
     */
    public static boolean isLibraryManaged(ResourceLocation reason) {
        return UNPOWERED.equals(reason) || TOGGLED_OFF.equals(reason);
    }
}
