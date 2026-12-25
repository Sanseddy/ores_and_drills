package dev.client.drill;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.drill.custom.CustomDrillAppearance;
import dev.drill.custom.CustomDrillBlocks;
import dev.drill.custom.CustomDrillComponents;
import dev.drill.custom.CustomDrillEntity;
import dev.registry.ModBlocks;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.NeoForgeRenderTypes;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/** Renders the single animated controller for a whole authored body. */
public final class CustomDrillGeoRenderer extends GeoBlockRenderer<CustomDrillEntity> {
    private static final ResourceLocation EMPTY_ANIMATION =
            ResourceLocation.fromNamespaceAndPath(
                    "ores_and_drills", "animations/custom_drill_empty.animation.json");

    public CustomDrillGeoRenderer() {
        super(new Model());
    }

    @Override
    public boolean shouldRenderOffScreen(CustomDrillEntity drill) {
        return drill.getBlockState().getValue(CustomDrillBlocks.MODELED);
    }

    @Override
    public AABB getRenderBoundingBox(CustomDrillEntity drill) {
        var layout = drill.layout();
        BlockPos origin = drill.getBlockPos();
        if (layout == null) return new AABB(origin);
        Direction front = drill.getBlockState().getValue(CustomDrillBlocks.FACING);
        BlockPos end =
                CustomDrillBlocks.cell(
                        origin, front, layout.width() - 1, layout.height() - 1, layout.depth() - 1);
        return new AABB(origin).minmax(new AABB(end)).inflate(1.0D);
    }

    @Override
    public RenderType getRenderType(
            CustomDrillEntity drill,
            ResourceLocation texture,
            MultiBufferSource bufferSource,
            float partialTick) {
        return resolveRenderType(drill.effectiveRenderAppearance().renderMode(), texture);
    }

    /**
     * Maps the profile's data-driven mode to real entity render layers. Cutout keeps the historical
     * double-sided GeckoLib layer; solid and cutout_mipped use standard back-face culling, while
     * translucent enables alpha blending and upload sorting.
     */
    static RenderType resolveRenderType(
            CustomDrillAppearance.RenderMode mode, ResourceLocation texture) {
        return switch (mode) {
            case SOLID -> RenderType.entitySolid(texture);
            case CUTOUT -> RenderType.entityCutoutNoCull(texture);
            case CUTOUT_MIPPED -> NeoForgeRenderTypes.getEntityCutoutMipped(texture);
            case TRANSLUCENT -> RenderType.entityTranslucent(texture);
        };
    }

    @Override
    public void render(
            CustomDrillEntity drill,
            float partialTick,
            PoseStack stack,
            MultiBufferSource buffers,
            int light,
            int overlay) {
        var state = drill.getBlockState();
        var layout = drill.layout();
        if (!state.getValue(CustomDrillBlocks.MODELED) || layout == null) return;

        Direction front = state.getValue(CustomDrillBlocks.FACING);
        int renderLight = bestRenderLight(drill, layout, front, light);
        CustomDrillAppearance effective = effectiveAppearance(drill);
        if (effective == null) {
            renderFallback(drill, stack, buffers, renderLight, overlay, front);
            return;
        }

        double right = (layout.width() - 1) / 2.0D;
        double back = (layout.depth() - 1) / 2.0D;
        stack.pushPose();
        drill.setRenderAppearance(effective);
        try {
            stack.translate(
                    -front.getStepZ() * right - front.getStepX() * back,
                    0,
                    front.getStepX() * right - front.getStepZ() * back);
            super.render(drill, partialTick, stack, buffers, renderLight, overlay);
        } finally {
            drill.setRenderAppearance(null);
            stack.popPose();
        }
    }

    /**
     * The controller cell can be roofed by another part of the same body, so sampling only its
     * position leaves a large modeled drill very dark. Use the brightest exposed face around the
     * body while keeping the world's real light map (day/night and lamps still apply).
     */
    private static int bestRenderLight(
            CustomDrillEntity drill,
            dev.drill.custom.CustomDrillProfiles.Layout layout,
            Direction front,
            int fallback) {
        Level level = drill.getLevel();
        if (level == null) return fallback;
        int best = fallback;
        BlockPos origin = drill.getBlockPos();
        for (int x = 0; x < layout.width(); x++) {
            for (int y = 0; y < layout.height(); y++) {
                for (int z = 0; z < layout.depth(); z++) {
                    BlockPos cell = CustomDrillBlocks.cell(origin, front, x, y, z);
                    for (Direction direction : Direction.values()) {
                        best =
                                Math.max(
                                        best,
                                        LevelRenderer.getLightColor(
                                                level, cell.relative(direction)));
                    }
                }
            }
        }
        return best;
    }

    @Nullable
    static CustomDrillAppearance effectiveAppearance(CustomDrillEntity drill) {
        var resolved = drill.appearance();
        var base = drill.baseAppearance();
        if (renderable(resolved)) return resolved;
        if (base != resolved && renderable(base)) return base;
        return null;
    }

    private static boolean renderable(CustomDrillAppearance appearance) {
        if (!appearance.modeled()) return false;
        if (!GeckoLibCache.getBakedModels().containsKey(appearance.model())) return false;
        if (appearance.animations() != null
                && !GeckoLibCache.getBakedAnimations().containsKey(appearance.animations()))
            return false;
        var resources = Minecraft.getInstance().getResourceManager();
        return resources.getResource(appearance.texture()).isPresent();
    }

    static boolean hasResource(@Nullable ResourceLocation id) {
        return id != null
                && Minecraft.getInstance().getResourceManager().getResource(id).isPresent();
    }

    @Override
    public void renderRecursively(
            PoseStack stack,
            CustomDrillEntity drill,
            GeoBone bone,
            RenderType type,
            MultiBufferSource buffers,
            VertexConsumer buffer,
            boolean isReRender,
            float partialTick,
            int packedLight,
            int packedOverlay,
            int colour) {
        CustomDrillComponents.BoneOverride override =
                drill.effectiveRenderAppearance().boneOverride(bone.getName());
        if (override == null) {
            super.renderRecursively(
                    stack,
                    drill,
                    bone,
                    type,
                    buffers,
                    buffer,
                    isReRender,
                    partialTick,
                    packedLight,
                    packedOverlay,
                    colour);
            return;
        }
        if (override.hide()) return;
        stack.pushPose();
        try {
            stack.translate(
                    override.translateX() / 16.0F,
                    override.translateY() / 16.0F,
                    override.translateZ() / 16.0F);
            stack.mulPose(Axis.ZP.rotationDegrees(override.rotateZ()));
            stack.mulPose(Axis.YP.rotationDegrees(override.rotateY()));
            stack.mulPose(Axis.XP.rotationDegrees(override.rotateX()));
            stack.scale(override.scaleX(), override.scaleY(), override.scaleZ());
            super.renderRecursively(
                    stack,
                    drill,
                    bone,
                    type,
                    buffers,
                    buffer,
                    isReRender,
                    partialTick,
                    packedLight,
                    packedOverlay,
                    colour);
        } finally {
            stack.popPose();
        }
    }

    @Override
    public void preRender(
            PoseStack stack,
            CustomDrillEntity drill,
            BakedGeoModel model,
            MultiBufferSource source,
            VertexConsumer buffer,
            boolean isReRender,
            float partialTick,
            int packedLight,
            int packedOverlay,
            int colour) {
        super.preRender(
                stack,
                drill,
                model,
                source,
                buffer,
                isReRender,
                partialTick,
                packedLight,
                packedOverlay,
                colour);
        stack.mulPose(Axis.YP.rotationDegrees(180.0F));
    }

    private static void renderFallback(
            CustomDrillEntity drill,
            PoseStack stack,
            MultiBufferSource buffers,
            int light,
            int overlay,
            Direction front) {
        var dispatcher = Minecraft.getInstance().getBlockRenderer();
        var layout = drill.layout();
        var controller = drill.getBlockState().setValue(CustomDrillBlocks.MODELED, false);
        var part = ModBlocks.CUSTOM_DRILL_PART.get().defaultBlockState();
        for (int x = 0; x < layout.width(); x++)
            for (int y = 0; y < layout.height(); y++) {
                for (int z = 0; z < layout.depth(); z++) {
                    BlockPos delta = CustomDrillBlocks.cell(BlockPos.ZERO, front, x, y, z);
                    stack.pushPose();
                    try {
                        stack.translate(delta.getX(), delta.getY(), delta.getZ());
                        dispatcher.renderSingleBlock(
                                (x | y | z) == 0 ? controller : part,
                                stack,
                                buffers,
                                light,
                                overlay);
                    } finally {
                        stack.popPose();
                    }
                }
            }
    }

    private static final class Model extends GeoModel<CustomDrillEntity> {
        @Override
        public ResourceLocation getModelResource(CustomDrillEntity drill) {
            return drill.effectiveRenderAppearance().model();
        }

        @Override
        public ResourceLocation getTextureResource(CustomDrillEntity drill) {
            var appearance = drill.effectiveRenderAppearance();
            if (drill.working()
                    && appearance.workingTexture() != null
                    && CustomDrillGeoRenderer.hasResource(appearance.workingTexture()))
                return appearance.workingTexture();
            return appearance.texture();
        }

        @Override
        public ResourceLocation getAnimationResource(CustomDrillEntity drill) {
            var id = drill.effectiveRenderAppearance().animations();
            return id == null ? EMPTY_ANIMATION : id;
        }
    }
}
