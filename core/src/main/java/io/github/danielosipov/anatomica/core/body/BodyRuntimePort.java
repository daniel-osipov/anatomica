package io.github.danielosipov.anatomica.core.body;

import io.github.danielosipov.anatomica.core.effect.EffectBlock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Storage, refresh, and transport port for a concrete body holder type {@code H}.
 */
public interface BodyRuntimePort<H> {
    UUID ownerId(H holder);

    boolean isClientSide(H holder);

    boolean isLocalPlayer(H holder);

    BodyState readBody(H holder);

    void writeBody(H holder, BodyState state);

    Optional<BodyAppearance> readClientAppearance(H holder);

    void writeClientAppearance(H holder, Optional<BodyAppearance> appearance);

    /** Client only: the full body the server streams to this viewer while it inspects {@code holder}. */
    Optional<BodyState> readInspectedBody(H holder);

    /** Re-applies the holder's effects after a body write or reload; {@code change} is relative to its last refresh. */
    void refreshHolder(H holder, BodyChange change);

    /** Server only: the holder's active {@code conceal} blocks, matching its current body (Spec 11.6). */
    List<EffectBlock.Conceal> concealments(H holder);

    void refreshDimensionsOnly(H holder);

    void sendOwnerBody(H holder, BodyState state);

    void sendAppearanceToTrackers(H holder, BodyAppearance appearance);

    void sendAppearanceToWatcher(H watcher, H target, BodyAppearance appearance);
}
