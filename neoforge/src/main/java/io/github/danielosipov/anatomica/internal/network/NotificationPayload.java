package io.github.danielosipov.anatomica.internal.network;

import io.github.danielosipov.anatomica.api.notification.Notification;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Server-&gt;client: a message for the owner HUD (Spec 13). */
public record NotificationPayload(Notification notification) implements CustomPacketPayload {
    public static final Type<NotificationPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "notification"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NotificationPayload> STREAM_CODEC = StreamCodec.composite(
            ItemStack.OPTIONAL_STREAM_CODEC, Notification::icon,
            ComponentSerialization.TRUSTED_STREAM_CODEC, Notification::text,
            ByteBufCodecs.INT, Notification::color,
            Notification::new).map(NotificationPayload::new, NotificationPayload::notification);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
