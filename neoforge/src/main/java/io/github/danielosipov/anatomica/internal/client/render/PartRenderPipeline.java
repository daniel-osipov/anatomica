package io.github.danielosipov.anatomica.internal.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.danielosipov.anatomica.api.AnatomicaApi;
import io.github.danielosipov.anatomica.api.body.BodyView;
import io.github.danielosipov.anatomica.api.body.Side;
import io.github.danielosipov.anatomica.api.body.VisibleImplant;
import io.github.danielosipov.anatomica.api.client.BodyPartRenderContext;
import io.github.danielosipov.anatomica.api.client.BodyPartRenderLayer;
import io.github.danielosipov.anatomica.core.AnatomicaId;
import io.github.danielosipov.anatomica.core.body.BodyAppearance;
import io.github.danielosipov.anatomica.core.body.BodySide;
import io.github.danielosipov.anatomica.core.body.CorePartState;
import io.github.danielosipov.anatomica.core.body.OriginRecord;
import io.github.danielosipov.anatomica.core.body.PartDefinition;
import io.github.danielosipov.anatomica.core.body.RenderBone;
import io.github.danielosipov.anatomica.core.body.VisibleImplantAppearance;
import io.github.danielosipov.anatomica.core.body.VisiblePartAppearance;
import io.github.danielosipov.anatomica.core.data.AnatomicaDataPack;
import io.github.danielosipov.anatomica.core.implant.ImplantDefinition;
import io.github.danielosipov.anatomica.core.implant.ImplantVisual;
import io.github.danielosipov.anatomica.internal.AnatomicaMod;
import io.github.danielosipov.anatomica.internal.body.AnatomicaRuntime;
import io.github.danielosipov.anatomica.internal.client.AnatomicaClientConfig;
import io.github.danielosipov.anatomica.internal.client.SkinCache;
import io.github.danielosipov.anatomica.internal.data.IdConvert;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelPart;

/**
 * Draws everything Anatomica adds to a humanoid body (Spec 11.2–11.5), shared by the player and mob layers, the
 * first-person hand and the corpse renderer: foreign-skin, replacement-texture and skinless limbs, implant JSON
 * cuboids, and mod layers.
 */
public final class PartRenderPipeline {
    /** Spec 11.7: in player skin format, so every bone and both arm widths fit. A resource pack can replace it. */
    private static final ResourceLocation SKINLESS_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(AnatomicaMod.MOD_ID, "textures/entity/skinless.png");

    /** A limb Anatomica draws itself instead of vanilla. */
    private record LimbOverride(ResourceLocation texture, boolean slim, boolean outerLayer) {}

    /** Who wears the body: the player or corpse owner, if it is one, and the arm width. */
    public record Wearer(Optional<UUID> id, boolean slimArms) {
        public Wearer(Optional<UUID> id, PlayerSkin skin) {
            this(id, skin.model() == PlayerSkin.Model.SLIM);
        }

        public static Wearer of(LivingEntity holder) {
            return holder instanceof AbstractClientPlayer player
                    ? new Wearer(Optional.of(player.getUUID()), player.getSkin()) : new Wearer(Optional.empty(), false);
        }
    }

    /** {@link #renderBody} color that leaves the textures untinted (opaque white). */
    public static final int NO_TINT = -1;

    private static final float PIXELS_PER_BLOCK = 16.0F;

    private PartRenderPipeline() {}

    /** Every bone and outer layer {@link #hideLimbs} may hide, in a fixed order. */
    public static List<ModelPart> modelParts(HumanoidModel<?> model) {
        return Arrays.stream(Limb.values())
                .flatMap(limb -> Stream.concat(Stream.of(limb.bone(model)), limb.outer(model).stream())).toList();
    }

    /**
     * Hides the vanilla bone and outer layer of every limb that is missing or that this pipeline redraws (foreign
     * skin, replacement texture, no skin). Callers restore visibility themselves.
     *
     * @param redrawn whether {@link #renderBody} will run for this model; if not, only missing limbs are hidden
     */
    public static void hideLimbs(BodyAppearance appearance, Wearer wearer, HumanoidModel<?> model, boolean redrawn) {
        AnatomicaDataPack pack = pack();
        for (Limb limb : Limb.values()) {
            if (appearance.isPartMissing(limb.partId)
                    || redrawn && limbOverride(appearance, limb.partId, wearer, pack).isPresent()) {
                limb.bone(model).visible = false;
                limb.outer(model).ifPresent(outer -> outer.visible = false);
            }
        }
    }

    /**
     * Third person, mobs and corpses: draws overridden limbs, cuboids and mod layers onto {@code parent}, whose bones
     * are already posed and whose transform is on {@code pose}. {@code color} tints the redrawn limbs (ARGB,
     * {@link #NO_TINT} for none), as vanilla tints a player who is invisible but shown to teammates.
     */
    public static void renderBody(Entity holder, Wearer wearer, HumanoidModel<?> parent, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay, float partialTick, int color) {
        BodyAppearance appearance = AnatomicaRuntime.body().resolveAppearance(holder);
        AnatomicaDataPack pack = pack();
        for (Limb limb : Limb.values()) {
            Optional<LimbOverride> override = limbOverride(appearance, limb.partId, wearer, pack);
            if (override.isEmpty()) {
                continue;
            }
            PlayerModel<AbstractClientPlayer> model = LimbModels.get(override.get().slim());
            if (model == null) {
                continue;
            }
            pose.pushPose();
            if (parent.young) {
                applyBabyScale(pose, limb.renderBone);
            }
            ModelPart bone = limb.bone(model);
            bone.copyFrom(limb.bone(parent));
            bone.visible = true;
            bone.render(pose, buffers.getBuffer(RenderType.entityTranslucent(override.get().texture())), light, overlay,
                    color);
            if (override.get().outerLayer()) {
                ModelPart outer = limb.playerOuter(model);
                outer.copyFrom(limb.bone(parent));
                outer.visible = true;
                outer.render(pose, buffers.getBuffer(RenderType.entityTranslucent(override.get().texture())), light,
                        overlay, color);
            }
            pose.popPose();
        }
        Frame frame = new Frame(holder, pose, buffers, light, overlay, partialTick, false, parent.young,
                bone -> boneOf(parent, bone), bone -> drawnBone(parent, bone, appearance, wearer, pack));
        renderExtras(frame, appearance, pack);
    }

    /**
     * Vanilla makes a baby's head and body smaller only while it draws the whole model
     * ({@code AgeableListModel#renderToBuffer}, with the values every {@link HumanoidModel} has). Single bones need
     * the same.
     */
    private static void applyBabyScale(PoseStack pose, RenderBone bone) {
        if (bone == RenderBone.HEAD) {
            pose.scale(0.75F, 0.75F, 0.75F);
            pose.translate(0.0F, 1.0F, 0.0F);
        } else {
            pose.scale(0.5F, 0.5F, 0.5F);
            pose.translate(0.0F, 1.5F, 0.0F);
        }
    }

    /**
     * First person: draws the local player's arm when Anatomica changes anything about it.
     *
     * @return whether the arm was handled (missing or drawn here), so vanilla must not draw it
     */
    public static boolean renderFirstPersonArm(AbstractClientPlayer player, HumanoidArm arm, PoseStack pose,
            MultiBufferSource buffers, int light, float partialTick) {
        BodyAppearance appearance = AnatomicaRuntime.body().resolveAppearance(player);
        Limb limb = arm == HumanoidArm.LEFT ? Limb.LEFT_ARM : Limb.RIGHT_ARM;
        if (appearance.isPartMissing(limb.partId)) {
            return true;
        }
        AnatomicaDataPack pack = pack();
        Wearer wearer = Wearer.of(player);
        Optional<LimbOverride> override = limbOverride(appearance, limb.partId, wearer, pack);
        RenderBone armBone = limb.renderBone;
        if (override.isEmpty() && !hasExtrasOn(armBone, appearance, pack)) {
            return false;
        }
        boolean slim = override.map(LimbOverride::slim).orElse(wearer.slimArms());
        PlayerModel<AbstractClientPlayer> model = LimbModels.get(slim);
        if (model == null) {
            return false;
        }
        model.attackTime = 0.0F;
        model.crouching = false;
        model.swimAmount = 0.0F;
        model.setupAnim(player, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        ModelPart bone = limb.bone(model);
        ModelPart outer = limb.playerOuter(model);
        bone.visible = true;
        bone.xRot = 0.0F;
        outer.xRot = 0.0F;
        if (override.isPresent()) {
            ResourceLocation texture = override.get().texture();
            bone.render(pose, buffers.getBuffer(RenderType.entityTranslucent(texture)), light, OverlayTexture.NO_OVERLAY);
            if (override.get().outerLayer()) {
                outer.visible = true;
                outer.render(pose, buffers.getBuffer(RenderType.entityTranslucent(texture)), light,
                        OverlayTexture.NO_OVERLAY);
            }
        } else {
            ResourceLocation texture = player.getSkin().texture();
            bone.render(pose, buffers.getBuffer(RenderType.entitySolid(texture)), light, OverlayTexture.NO_OVERLAY);
            PlayerModelPart sleeve = arm == HumanoidArm.LEFT ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE;
            if (player.isModelPartShown(sleeve)) {
                outer.visible = true;
                outer.render(pose, buffers.getBuffer(RenderType.entityTranslucent(texture)), light,
                        OverlayTexture.NO_OVERLAY);
            }
        }
        Frame frame = new Frame(player, pose, buffers, light, OverlayTexture.NO_OVERLAY, partialTick, true,
                false, b -> b == armBone ? bone : null, b -> bone);
        renderExtras(frame, appearance, pack);
        return true;
    }

    /** The bone whose box is on the screen: this pipeline's own if it redraws the limb, else {@code parent}'s. */
    private static ModelPart drawnBone(HumanoidModel<?> parent, RenderBone bone, BodyAppearance appearance,
            Wearer wearer, AnatomicaDataPack pack) {
        return Limb.of(bone).flatMap(limb -> limbOverride(appearance, limb.partId, wearer, pack)
                .map(override -> LimbModels.get(override.slim())).map(limb::bone)).orElseGet(() -> boneOf(parent, bone));
    }

    /**
     * One holder's draw call. {@code bones} returns {@code null} for bones not drawn now, and {@code boxes} the bone that
     * has the box drawn there.
     */
    private record Frame(Entity holder, PoseStack pose, MultiBufferSource buffers, int light, int overlay,
            float partialTick, boolean firstPerson, boolean baby, Function<RenderBone, ModelPart> bones,
            Function<RenderBone, ModelPart> boxes) {
        float centerX(RenderBone bone) {
            return LimbModels.center(boxes.apply(bone)).x();
        }

        boolean draws(RenderBone bone) {
            return bones.apply(bone) != null;
        }

        /** Moves into the space of {@code bone}, which must be drawn; the caller pops. */
        void pushBone(RenderBone bone) {
            pose.pushPose();
            if (baby) {
                applyBabyScale(pose, bone);
            }
            bones.apply(bone).translateAndRotate(pose);
        }
    }

    /** Cuboids, implant layers and part layers. */
    private static void renderExtras(Frame frame, BodyAppearance appearance, AnatomicaDataPack pack) {
        BodyViewHolder view = new BodyViewHolder(frame.holder());
        boolean cuboids = AnatomicaClientConfig.RENDER_ATTACHMENTS.get();
        for (VisibleImplantAppearance vis : appearance.visibleImplants()) {
            RenderBone bone = renderBone(pack, vis.hostPartId());
            if (!frame.draws(bone)) {
                continue;
            }
            ImplantDefinition def = pack.implant(vis.implantId(), vis.variant()).orElse(null);
            if (cuboids && def != null && def.visual().isPresent()) {
                for (CuboidModelCache.BakedCuboid cuboid : CuboidModelCache.get(def.visual().get(), vis.side())) {
                    frame.pushBone(bone);
                    if (cuboid.center()) {
                        frame.pose().translate(frame.centerX(bone) / PIXELS_PER_BLOCK, 0.0F, 0.0F);
                    }
                    cuboid.part().render(frame.pose(),
                            frame.buffers().getBuffer(RenderType.entityCutoutNoCull(cuboid.texture())),
                            frame.light(), frame.overlay());
                    frame.pose().popPose();
                }
            }
            List<BodyPartRenderLayer> layers = BodyLayerRegistry.implantLayers(IdConvert.toMc(vis.implantId()));
            if (!layers.isEmpty()) {
                VisibleImplant api = new VisibleImplant(IdConvert.toMc(vis.implantId()), vis.variant(),
                        IdConvert.toMc(vis.hostPartId()), vis.slotId(), vis.inactive());
                runLayers(frame, view, layers, IdConvert.toMc(vis.hostPartId()), Optional.of(api), vis.side(), bone);
            }
        }
        for (Map.Entry<ResourceLocation, List<BodyPartRenderLayer>> entry : BodyLayerRegistry.partLayers().entrySet()) {
            AnatomicaId partId = IdConvert.toCore(entry.getKey());
            if (appearance.isPartMissing(partId)) {
                continue;
            }
            RenderBone bone = renderBone(pack, partId);
            if (frame.draws(bone)) {
                runLayers(frame, view, entry.getValue(), entry.getKey(), Optional.empty(),
                        pack.schema().part(partId).map(PartDefinition::side).orElse(BodySide.NONE), bone);
            }
        }
    }

    private static void runLayers(Frame frame, BodyViewHolder view, List<BodyPartRenderLayer> layers,
            ResourceLocation partId, Optional<VisibleImplant> implant, BodySide side, RenderBone bone) {
        for (BodyPartRenderLayer layer : layers) {
            frame.pushBone(bone);
            layer.render(new Context(frame, view, partId, implant, Side.valueOf(side.name()), bone, frame.bones().apply(bone)));
            frame.pose().popPose();
        }
    }

    private static boolean hasExtrasOn(RenderBone bone, BodyAppearance appearance, AnatomicaDataPack pack) {
        boolean cuboids = AnatomicaClientConfig.RENDER_ATTACHMENTS.get();
        for (VisibleImplantAppearance vis : appearance.visibleImplants()) {
            if (renderBone(pack, vis.hostPartId()) != bone) {
                continue;
            }
            ImplantDefinition def = pack.implant(vis.implantId(), vis.variant()).orElse(null);
            boolean hasCuboids = def != null && def.visual().map(v -> !v.cuboids().isEmpty()).orElse(false);
            if ((cuboids && hasCuboids) || !BodyLayerRegistry.implantLayers(IdConvert.toMc(vis.implantId())).isEmpty()) {
                return true;
            }
        }
        for (ResourceLocation partId : BodyLayerRegistry.partLayers().keySet()) {
            if (renderBone(pack, IdConvert.toCore(partId)) == bone) {
                return true;
            }
        }
        return false;
    }

    private static Optional<LimbOverride> limbOverride(BodyAppearance appearance, AnatomicaId partId, Wearer wearer,
            AnatomicaDataPack pack) {
        VisiblePartAppearance part = appearance.visibleParts().get(partId);
        if (part != null && part.state() == CorePartState.MISSING) {
            return Optional.empty();
        }
        if (part != null && part.state() == CorePartState.REPLACED) {
            Optional<ImplantVisual> visual = part.replacementId()
                    .flatMap(id -> pack.implant(id, part.replacementVariant()))
                    .flatMap(ImplantDefinition::visual);
            if (visual.isPresent() && visual.get().texture().isPresent()) {
                boolean slim = switch (visual.get().armModel()) {
                    case WEARER -> wearer.slimArms();
                    case SLIM -> true;
                    case WIDE -> false;
                };
                return Optional.of(new LimbOverride(IdConvert.toMc(visual.get().texture().get()), slim,
                        visual.get().outerLayer()));
            }
        }
        if (appearance.skinless()) {
            return Optional.of(new LimbOverride(SKINLESS_TEXTURE, wearer.slimArms(), false));
        }
        if (part != null && part.state() == CorePartState.NATURAL
                && part.origin() instanceof OriginRecord.Player(UUID uuid, Optional<String> name)
                && !wearer.id().map(uuid::equals).orElse(false)
                && AnatomicaClientConfig.RENDER_FOREIGN_SKINS.get()) {
            // The skin texture decides the arm width, whatever model the donor had.
            PlayerSkin foreign = SkinCache.skin(uuid, name.orElse(""));
            return Optional.of(new LimbOverride(foreign.texture(), foreign.model() == PlayerSkin.Model.SLIM, true));
        }
        return Optional.empty();
    }

    private static RenderBone renderBone(AnatomicaDataPack pack, AnatomicaId partId) {
        return pack.schema().part(partId).map(PartDefinition::renderBone).orElse(RenderBone.NONE);
    }

    private static ModelPart boneOf(HumanoidModel<?> model, RenderBone bone) {
        return switch (bone) {
            case HEAD -> model.head;
            case BODY -> model.body;
            case LEFT_ARM -> model.leftArm;
            case RIGHT_ARM -> model.rightArm;
            case LEFT_LEG -> model.leftLeg;
            case RIGHT_LEG -> model.rightLeg;
            case NONE -> null;
        };
    }

    private static AnatomicaDataPack pack() {
        return AnatomicaRuntime.body().dataPack(true);
    }

    /** Builds the API body view at most once per frame, and only when a mod layer asks for it. */
    private static final class BodyViewHolder {
        private final Entity holder;
        private BodyView view;

        BodyViewHolder(Entity holder) {
            this.holder = holder;
        }

        BodyView get() {
            if (view == null) {
                view = AnatomicaApi.body(holder).orElseThrow();
            }
            return view;
        }
    }

    private record Context(Frame frame, BodyViewHolder view, ResourceLocation partId,
            Optional<VisibleImplant> implant, Side side, RenderBone renderBone, ModelPart bone) implements BodyPartRenderContext {
        @Override
        public float limbCenterX() {
            return frame.centerX(renderBone);
        }

        @Override
        public Entity entity() {
            return frame.holder();
        }

        @Override
        public BodyView body() {
            return view.get();
        }

        @Override
        public PoseStack poseStack() {
            return frame.pose();
        }

        @Override
        public MultiBufferSource bufferSource() {
            return frame.buffers();
        }

        @Override
        public int packedLight() {
            return frame.light();
        }

        @Override
        public int packedOverlay() {
            return frame.overlay();
        }

        @Override
        public float partialTick() {
            return frame.partialTick();
        }

        @Override
        public boolean firstPerson() {
            return frame.firstPerson();
        }
    }
}
