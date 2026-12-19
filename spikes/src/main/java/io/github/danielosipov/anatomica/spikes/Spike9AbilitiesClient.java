package io.github.danielosipov.anatomica.spikes;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Spike 9 (client): 4 unbound ability keys + 1 radial key, Vanilla input edge detection, asset-free radial screen.
 */
public final class Spike9AbilitiesClient {
    private static final String CATEGORY = "key.categories.anatomica_spikes";
    private static final KeyMapping[] ABILITY_KEYS = new KeyMapping[Spike9Abilities.SLOT_COUNT];
    private static final KeyMapping RADIAL_KEY = new KeyMapping("key.anatomica_spikes.radial",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);
    private static boolean wasJumpDown;

    static {
        for (int i = 0; i < ABILITY_KEYS.length; i++) {
            ABILITY_KEYS[i] = new KeyMapping("key.anatomica_spikes.ability_" + (i + 1),
                    InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);
        }
    }

    private Spike9AbilitiesClient() {}

    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        for (KeyMapping key : ABILITY_KEYS) {
            event.register(key);
        }
        event.register(RADIAL_KEY);
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.getConnection() == null) {
            return;
        }
        for (int i = 0; i < ABILITY_KEYS.length; i++) {
            while (ABILITY_KEYS[i].consumeClick()) {
                PacketDistributor.sendToServer(new Spike9Abilities.ActivatePayload(i));
            }
        }
        while (RADIAL_KEY.consumeClick()) {
            if (mc.screen == null) {
                mc.setScreen(new RadialScreen());
            }
        }
        boolean jumpDown = mc.options.keyJump.isDown();
        if (jumpDown && !wasJumpDown && mc.screen == null && !player.onGround() && !player.getAbilities().flying
                && !player.isInWater() && !player.onClimbable() && !player.isPassenger() && !player.isFallFlying()) {
            PacketDistributor.sendToServer(new Spike9Abilities.TriggerPayload(Spike9Abilities.Trigger.MID_AIR_JUMP.ordinal()));
        }
        wasJumpDown = jumpDown;
    }

    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (event.isAttack() && Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new Spike9Abilities.TriggerPayload(Spike9Abilities.Trigger.ATTACK.ordinal()));
        }
    }

    /** Hold-to-open radial menu: hover an ability, press 1–4 to bind it; releasing the radial key closes it. */
    static final class RadialScreen extends Screen {
        private static final List<String> ABILITIES = Spike9Abilities.KNOWN_ABILITIES.stream().sorted().toList();
        private static final int RADIUS = 60;
        private static final int BOX = 22;
        private int hovered = -1;

        RadialScreen() {
            super(Component.literal("Spike 9 radial"));
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void tick() {
            long window = Minecraft.getInstance().getWindow().getWindow();
            if (!InputConstants.isKeyDown(window, RADIAL_KEY.getKey().getValue())) {
                onClose();
            }
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int cx = width / 2;
            int cy = height / 2;
            double mouseAngle = Math.atan2(mouseY - cy, mouseX - cx);
            hovered = -1;
            double best = Double.MAX_VALUE;
            for (int i = 0; i < ABILITIES.size(); i++) {
                double a = angleOf(i);
                double diff = Math.abs(Math.atan2(Math.sin(mouseAngle - a), Math.cos(mouseAngle - a)));
                if (diff < best && Math.hypot(mouseX - cx, mouseY - cy) > BOX / 2.0) {
                    best = diff;
                    hovered = i;
                }
            }
            for (int i = 0; i < ABILITIES.size(); i++) {
                int x = cx + (int) Math.round(Math.cos(angleOf(i)) * RADIUS);
                int y = cy + (int) Math.round(Math.sin(angleOf(i)) * RADIUS);
                g.fill(x - BOX / 2, y - BOX / 2, x + BOX / 2, y + BOX / 2, i == hovered ? 0xC0FFFFFF : 0x80000000);
                g.renderItem(new ItemStack("glow".equals(ABILITIES.get(i)) ? Items.GLOWSTONE_DUST : Items.FEATHER),
                        x - 8, y - 8);
                g.drawCenteredString(font, ABILITIES.get(i) + slotSuffix(ABILITIES.get(i)), x, y + BOX / 2 + 2, 0xFFFFFF);
            }
            g.drawCenteredString(font, "hover + 1-4 to bind", cx, cy - 4, 0xAAAAAA);
        }

        private static String slotSuffix(String ability) {
            String[] bindings = Spike9Abilities.clientBindings;
            for (int s = 0; s < bindings.length; s++) {
                if (ability.equals(bindings[s])) {
                    return " [" + (s + 1) + "]";
                }
            }
            return "";
        }

        private double angleOf(int i) {
            return -Math.PI / 2 + i * (2 * Math.PI / ABILITIES.size());
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            int slot = keyCode - GLFW.GLFW_KEY_1;
            if (slot >= 0 && slot < Spike9Abilities.SLOT_COUNT && hovered >= 0) {
                PacketDistributor.sendToServer(new Spike9Abilities.BindPayload(slot, ABILITIES.get(hovered)));
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
    }
}
