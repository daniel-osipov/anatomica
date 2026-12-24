package io.github.danielosipov.anatomica.internal.storage;

import com.mojang.serialization.Codec;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.BodyState;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import java.util.Optional;
import java.util.function.Supplier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * NeoForge Data Attachments for persisted body state and transient client remote-player appearance.
 */
public final class BodyAttachments {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, AnatomicaMod.MOD_ID);

    /**
     * Authoritative Storage Format v1 body attachment (death reset handled explicitly in Clone event).
     */
    public static final Supplier<AttachmentType<BodyState>> BODY = ATTACHMENTS.register("body",
            () -> AttachmentType.builder(BodyState::empty)
                    .serialize(BodyNbtCodecs.BODY_STATE_CODEC)
                    .build());

    /**
     * The spawn type of a mob whose loadouts are not rolled yet (Spec 4.1). Saved, because a mob of a freshly
     * generated chunk is stored before its first tick. Absent on every other entity.
     */
    public static final Supplier<AttachmentType<String>> PENDING_LOADOUT = ATTACHMENTS.register("pending_loadout",
            () -> AttachmentType.builder(() -> "").serialize(Codec.STRING).build());

    /**
     * Transient client-only appearance attachment populated for remote players via {@code SyncAppearancePayload}.
     */
    public static final Supplier<AttachmentType<Optional<BodyAppearance>>> CLIENT_APPEARANCE =
            ATTACHMENTS.register("client_appearance",
                    () -> AttachmentType.<Optional<BodyAppearance>>builder(Optional::empty).build());

    /**
     * Transient owner resources from the owner sync (Spec 13.1); empty on the server and for every other player.
     */
    public static final Supplier<AttachmentType<OwnerResources>> OWNER_RESOURCES = ATTACHMENTS.register(
            "owner_resources", () -> AttachmentType.builder(() -> OwnerResources.NONE).build());

    /**
     * Present on a dead player whose {@link #BODY} is the respawned one already. Transient: a player who comes back dead
     * has a {@code deathTime} instead.
     */
    public static final Supplier<AttachmentType<Boolean>> DEATH_ROUTED = ATTACHMENTS.register("death_routed",
            () -> AttachmentType.builder(() -> Boolean.TRUE).build());

    private BodyAttachments() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }
}
