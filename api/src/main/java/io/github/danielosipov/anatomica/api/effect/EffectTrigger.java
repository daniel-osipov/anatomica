package io.github.danielosipov.anatomica.api.effect;

/**
 * What ran an effect action.
 */
public enum EffectTrigger {
    /** An active ability was activated. */
    ABILITY,
    /** The holder let go of an ability ({@code on_release}). */
    ABILITY_RELEASE,
    /** The holder took damage ({@code on_damage_taken}). */
    DAMAGE_TAKEN,
    /** The holder damaged another entity ({@code on_attack}). */
    ATTACK,
    /** The holder jumped ({@code on_jump}). */
    JUMP,
    /** The holder finished eating ({@code on_eat}). */
    EAT,
    /** A tick interval elapsed ({@code on_tick}). */
    TICK,
    /** The holder died; runs before death routing ({@code on_death}). */
    DEATH,
    /** A {@code prevent_death} block saved the holder from dying. */
    PREVENT_DEATH,
    /** Damage is about to be applied to the holder ({@code on_incoming_damage}). */
    INCOMING_DAMAGE,
    /** The implant was installed; runs after the procedure committed ({@code on_install}). */
    INSTALL,
    /** The implant was removed; runs after the procedure committed ({@code on_remove}). */
    REMOVE,
    /** The instance gained its first inactive reason ({@code on_inactive}). */
    INACTIVE,
    /** The instance lost its last inactive reason ({@code on_active}). */
    ACTIVE,
    /** The holder respawned with the implant ({@code on_respawn}). */
    RESPAWN
}
