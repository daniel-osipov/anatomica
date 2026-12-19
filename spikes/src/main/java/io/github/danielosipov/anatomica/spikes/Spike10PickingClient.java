package io.github.danielosipov.anatomica.spikes;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/**
 * Spike 10: ray-picking body parts on the rotated 3D player model inside a Screen.
 *
 * <p>A render layer captures each bone's posed cube matrices (model → GUI pixels) while the spike screen draws the
 * model. The mouse is a line along GUI z (orthographic GUI projection); each box is hit-tested in its own local space
 * via the inverse matrix, and the hit whose visible face has the highest GUI z wins. Eye/ear marker boxes (head-bone
 * pixels, spike-only constants) win only where their surface is at or in front of the visible bone surface.
 */
public final class Spike10PickingClient {
    private static final KeyMapping OPEN_KEY = new KeyMapping("key.anatomica_spikes.spike10_picking",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.anatomica_spikes");

    /** Marker boxes in head-bone pixel space: {minX, minY, minZ, maxX, maxY, maxZ}. Front of the face is -Z, player's left is +X. */
    private static final List<MarkerBox> MARKERS = List.of(
            new MarkerBox("left_eye", new float[] {1, -4, -4.5F, 3, -3, -3.5F}),
            new MarkerBox("right_eye", new float[] {-3, -4, -4.5F, -1, -3, -3.5F}),
            new MarkerBox("left_ear", new float[] {4, -5, -1, 4.75F, -3, 1}),
            new MarkerBox("right_ear", new float[] {-4.75F, -5, -1, -4, -3, 1}));

    /** Tolerance (GUI pixels) for a marker lying flush on its host bone's surface. */
    private static final float SURFACE_EPSILON = 0.01F;

    private static boolean capturing;
    private static final List<PickBox> CAPTURED = new ArrayList<>();

    private Spike10PickingClient() {}

    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_KEY);
    }

    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : PlayerSkin.Model.values()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new CaptureLayer(renderer));
            }
        }
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (OPEN_KEY.consumeClick()) {
            if (mc.screen == null && mc.player != null) {
                LivingEntity target = mc.player;
                if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Player other) {
                    target = other;
                }
                mc.setScreen(new PickingScreen(target));
            }
        }
    }

    record MarkerBox(String part, float[] box) {}

    /** One hit-testable box: inverse of its model→GUI matrix, local AABB in model units, and a priority. */
    record PickBox(String part, Matrix4f toGui, Matrix4f toLocal, float[] aabb, boolean marker) {}

    record Hit(String part, float guiZ, boolean marker) {}

    /** Slab test of the GUI line (x, y, *) against a box; returns the GUI z of the visible (front) face. */
    static Optional<Hit> hitTest(PickBox box, float mouseX, float mouseY) {
        Vector3f origin = box.toLocal().transformPosition(new Vector3f(mouseX, mouseY, 0));
        Vector3f dir = box.toLocal().transformDirection(new Vector3f(0, 0, 1));
        float tMin = Float.NEGATIVE_INFINITY;
        float tMax = Float.POSITIVE_INFINITY;
        float[] o = {origin.x, origin.y, origin.z};
        float[] d = {dir.x, dir.y, dir.z};
        for (int axis = 0; axis < 3; axis++) {
            float lo = box.aabb()[axis];
            float hi = box.aabb()[axis + 3];
            if (Math.abs(d[axis]) < 1.0e-7F) {
                if (o[axis] < lo || o[axis] > hi) {
                    return Optional.empty();
                }
                continue;
            }
            float t1 = (lo - o[axis]) / d[axis];
            float t2 = (hi - o[axis]) / d[axis];
            tMin = Math.max(tMin, Math.min(t1, t2));
            tMax = Math.min(tMax, Math.max(t1, t2));
            if (tMin > tMax) {
                return Optional.empty();
            }
        }
        // origin at GUI z = 0 with unit GUI z direction: the line parameter equals GUI z.
        return Optional.of(new Hit(box.part(), tMax, box.marker()));
    }

    static Optional<Hit> pick(List<PickBox> boxes, float mouseX, float mouseY) {
        // Front-most box wins; a marker wins ties with its host so it stays selectable on the surface it sits on.
        Hit bone = null;
        Hit marker = null;
        for (PickBox box : boxes) {
            Optional<Hit> hit = hitTest(box, mouseX, mouseY);
            if (hit.isEmpty()) {
                continue;
            }
            Hit h = hit.get();
            if (h.marker()) {
                marker = marker == null || h.guiZ() > marker.guiZ() ? h : marker;
            } else {
                bone = bone == null || h.guiZ() > bone.guiZ() ? h : bone;
            }
        }
        if (marker != null && (bone == null || marker.guiZ() >= bone.guiZ() - SURFACE_EPSILON)) {
            return Optional.of(marker);
        }
        return Optional.ofNullable(bone);
    }

    private static final class CaptureLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        CaptureLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer entity,
                float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {
            if (!capturing) {
                return;
            }
            PlayerModel<AbstractClientPlayer> model = getParentModel();
            capture("head", model.head, poseStack, true);
            capture("torso", model.body, poseStack, false);
            capture("left_arm", model.leftArm, poseStack, false);
            capture("right_arm", model.rightArm, poseStack, false);
            capture("left_leg", model.leftLeg, poseStack, false);
            capture("right_leg", model.rightLeg, poseStack, false);
        }

        private static void capture(String part, ModelPart bone, PoseStack poseStack, boolean withMarkers) {
            if (!bone.visible) {
                return;
            }
            bone.visit(poseStack, (pose, path, index, cube) -> {
                if (!path.isEmpty()) {
                    return; // children (none on vanilla base bones) are ignored in the spike
                }
                Matrix4f toGui = new Matrix4f(pose.pose()).scale(1.0F / 16.0F);
                Matrix4f toLocal = new Matrix4f(toGui).invert();
                CAPTURED.add(new PickBox(part, toGui, toLocal,
                        new float[] {cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ}, false));
                if (withMarkers && index == 0) {
                    for (MarkerBox marker : MARKERS) {
                        CAPTURED.add(new PickBox(marker.part(), toGui, toLocal, marker.box(), true));
                    }
                }
            });
        }
    }

    private static final class PickingScreen extends Screen {
        private final LivingEntity target;
        private float yaw;
        private float pitch;
        private int scale = 60;
        private List<PickBox> frame = List.of();
        private String hovered = "-";
        private final Set<String> selected = new LinkedHashSet<>();
        private boolean dragged;

        PickingScreen(LivingEntity target) {
            super(Component.literal("Spike 10 picking"));
            this.target = target;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            super.render(g, mouseX, mouseY, partialTick);
            int cx = width / 2;
            int cy = height / 2 + scale;

            float bodyRot = target.yBodyRot;
            float yRot = target.getYRot();
            float xRot = target.getXRot();
            float headO = target.yHeadRotO;
            float head = target.yHeadRot;
            target.yBodyRot = 180.0F + yaw;
            target.setYRot(180.0F + yaw);
            target.setXRot(0.0F);
            target.yHeadRot = target.getYRot();
            target.yHeadRotO = target.getYRot();

            Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI);
            Quaternionf camera = new Quaternionf().rotateX(pitch * (float) (Math.PI / 180.0));
            pose.mul(camera);
            CAPTURED.clear();
            capturing = true;
            try {
                InventoryScreen.renderEntityInInventory(g, cx, cy, scale, new Vector3f(), pose, camera, target);
            } finally {
                capturing = false;
                target.yBodyRot = bodyRot;
                target.setYRot(yRot);
                target.setXRot(xRot);
                target.yHeadRotO = headO;
                target.yHeadRot = head;
            }
            frame = List.copyOf(CAPTURED);

            hovered = pick(frame, mouseX, mouseY).map(Hit::part).orElse("-");
            for (PickBox box : frame) {
                if (box.part().equals(hovered) || selected.contains(box.part())) {
                    drawEdges(g, box, selected.contains(box.part()) ? 0xFF00FF00 : 0xFFFF4040);
                }
            }
            g.drawString(font, "Hovered: " + hovered + "   Selected: " + (selected.isEmpty() ? "-" : String.join(", ", selected)), 8, 8, 0xFFFFFF);
            g.drawString(font, String.format("yaw %.0f  pitch %.0f  scale %d  guiScale %.1f  boxes %d",
                    yaw, pitch, scale, minecraft.getWindow().getGuiScale(), frame.size()), 8, 20, 0xA0A0A0);
            g.drawString(font, "Click: select   Shift+click: add/remove   Drag: rotate   Wheel: zoom   R: reset   L: lie down (corpse pose)", 8, 32, 0xA0A0A0);
        }

        /** Draws the 12 box edges in screen pixels (pose scaled by 1/guiScale) so lines stay thin at any GUI scale. */
        private void drawEdges(GuiGraphics g, PickBox box, int color) {
            float guiScale = (float) minecraft.getWindow().getGuiScale();
            float[] a = box.aabb();
            Vector3f[] corners = new Vector3f[8];
            for (int i = 0; i < 8; i++) {
                corners[i] = box.toGui().transformPosition(new Vector3f(
                        (i & 1) == 0 ? a[0] : a[3], (i & 2) == 0 ? a[1] : a[4], (i & 4) == 0 ? a[2] : a[5]))
                        .mul(guiScale);
            }
            g.pose().pushPose();
            g.pose().scale(1.0F / guiScale, 1.0F / guiScale, 1.0F);
            for (int i = 0; i < 8; i++) {
                for (int bit = 1; bit < 8; bit <<= 1) {
                    if ((i & bit) == 0) {
                        drawLine(g, corners[i], corners[i | bit], color);
                    }
                }
            }
            g.pose().popPose();
        }

        private static void drawLine(GuiGraphics g, Vector3f from, Vector3f to, int color) {
            int steps = Math.max(1, Math.round(Math.max(Math.abs(to.x - from.x), Math.abs(to.y - from.y))));
            for (int step = 0; step <= steps; step++) {
                float t = (float) step / steps;
                int x = Math.round(from.x + (to.x - from.x) * t);
                int y = Math.round(from.y + (to.y - from.y) * t);
                g.fill(x - 1, y - 1, x + 1, y + 1, 400, color);
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button == 0) {
                dragged = false;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        /** Selects on release so that a drag (rotation) never changes the selection. */
        @Override
        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            if (button == 0 && !dragged) {
                Optional<String> part = pick(frame, (float) mouseX, (float) mouseY).map(Hit::part);
                // Clicking a selected part always deselects it; Shift keeps the rest of the selection when adding.
                if (part.isEmpty()) {
                    if (!hasShiftDown()) {
                        selected.clear();
                    }
                } else if (!selected.remove(part.get())) {
                    if (!hasShiftDown()) {
                        selected.clear();
                    }
                    selected.add(part.get());
                }
                AnatomicaSpikesMod.LOGGER.info("[Spike10] click ({}, {}) yaw={} pitch={} guiScale={} -> {}",
                        mouseX, mouseY, yaw, pitch, minecraft.getWindow().getGuiScale(), selected);
            }
            return super.mouseReleased(mouseX, mouseY, button);
        }

        @Override
        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            dragged = true;
            yaw += (float) dragX * 2.0F;
            pitch -= (float) dragY * 2.0F;
            return true;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
            scale = Math.max(10, Math.min(200, scale + (int) Math.signum(scrollY) * 5));
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_R) {
                yaw = 0;
                pitch = 0;
                scale = 60;
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_L) {
                pitch = 90;
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
    }
}
