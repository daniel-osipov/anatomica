package io.github.danielosipov.anatomica.internal.client;

import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.ImplantInstance;
import io.github.danielosipov.anatomica.api.runtime.AbilityInput;
import io.github.danielosipov.anatomica.internal.network.AbilityPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Reports Vanilla inputs that trigger abilities, only when an active implant offers an ability for them, so ordinary
 * jumping and attacking sends nothing. Hotkeys are handled in {@code client.ability}.
 */
public final class AbilityClientInput {
    private static boolean wasJumpDown;

    private AbilityClientInput() {}

    /** Before the player moves: afterwards a jump off the ground would already count as in mid-air. */
    public static void onClientTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.getConnection() == null) {
            return;
        }
        boolean jumpDown = mc.options.keyJump.isDown();
        if (jumpDown && !wasJumpDown && mc.screen == null && !player.onGround() && !player.getAbilities().flying
                && !player.isInWater() && !player.onClimbable() && !player.isPassenger() && !player.isFallFlying()
                && offers(player, AbilityInput.MID_AIR_JUMP)) {
            send(mc.getConnection(), new AbilityPayloads.VanillaTrigger(AbilityPayloads.Trigger.MID_AIR_JUMP.ordinal()));
        }
        wasJumpDown = jumpDown;
    }

    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.isAttack() && mc.player != null && mc.getConnection() != null && offers(mc.player, AbilityInput.ATTACK)) {
            send(mc.getConnection(), new AbilityPayloads.VanillaTrigger(AbilityPayloads.Trigger.ATTACK.ordinal()));
        }
    }

    private static boolean offers(LocalPlayer player, AbilityInput input) {
        BodyView view = AnatomicaApi.body(player).orElse(null);
        if (view == null) {
            return false;
        }
        for (ImplantInstance inst : view.implants()) {
            if (inst.active() && view.abilities(inst.instanceId()).stream().anyMatch(a -> a.input() == input)) {
                return true;
            }
        }
        return false;
    }

    public static void send(ClientPacketListener connection, CustomPacketPayload payload) {
        if (connection.hasChannel(payload)) {
            PacketDistributor.sendToServer(payload);
        }
    }
}
