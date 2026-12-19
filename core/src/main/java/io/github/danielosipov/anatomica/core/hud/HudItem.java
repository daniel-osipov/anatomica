package io.github.danielosipov.anatomica.core.hud;

import io.github.danielosipov.anatomica.core.AnatomicaId;

/** One row an implant's {@code hud} block asks for (Spec 13). */
public sealed interface HudItem {
    /** The state of a resource, also one whose definition says {@code "hud": "never"}. */
    record Resource(AnatomicaId resource) implements HudItem {}

    /** The state or remaining cooldown of an ability of the same implant, also one without a hotkey. */
    record Ability(AnatomicaId ability) implements HudItem {}
}
