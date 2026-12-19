package dev.client.drill;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.drill.custom.CustomDrillBlocks;
import dev.drill.custom.CustomDrillEntity;
import dev.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/** Renders the single animated controller for a whole authored body. */
public final class CustomDrillGeoRenderer extends GeoBlockRenderer<CustomDrillEntity> {
    private static final ResourceLocation EMPTY_ANIMATION = ResourceLocation.fromNamespaceAndPath(
            "ores_and_drills", "animations/custom_drill_empty.animation.json");

    public CustomDrillGeoRenderer() { super(new Model()); }

    @Override public boolean shouldRenderOffScreen(CustomDrillEntity drill) {
        return drill.getBlockState().getValue(CustomDrillBlocks.MODELED);
    }

    @Override public AABB getRenderBoundingBox(CustomDrillEntity drill) {
        var layout = drill.layout();
        BlockPos origin = drill.getBlockPos();
        if (layout == null) return new AABB(origin);
        Direction front = drill.getBlockState().getValue(CustomDrillBlocks.FACING);
        BlockPos end = CustomDrillBlocks.cell(origin, front, layout.width() - 1,
                layout.height() - 1, layout.depth() - 1);
        return new AABB(origin).minmax(new AABB(end)).inflate(1.0D);
    }

    @Override public RenderType getRenderType(CustomDrillEntity drill, ResourceLocation texture,
            MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityCutoutNoCull(texture);
    }

    @Override public void render(CustomDrillEntity drill, float partialTick, PoseStack stack,
            MultiBufferSource buffers, int light, int overlay) {
        var state = drill.getBlockState();
        var layout = drill.layout();
        if (!state.getValue(CustomDrillBlocks.MODELED) || layout == null) return;

        Direction front = state.getValue(CustomDrillBlocks.FACING);
        var appearance = drill.appearance();
        if (!appearance.modeled()
                || !GeckoLibCache.getBakedModels().containsKey(appearance.model())
                || (appearance.animations() != null
                        && !GeckoLibCache.getBakedAnimations().containsKey(appearance.animations()))
                || Minecraft.getInstance().getResourceManager().getResource(appearance.texture()).isEmpty()) {
            renderFallback(drill, stack, buffers, light, overlay, front);
            return;
        }

        double right = (layout.width() - 1) / 2.0D;
        double back = (layout.depth() - 1) / 2.0D;
        stack.pushPose();
        try {
            stack.translate(-front.getStepZ() * right - front.getStepX() * back, 0,
                    front.getStepX() * right - front.getStepZ() * back);
            super.render(drill, partialTick, stack, buffers, light, overlay);
        } finally {
            stack.popPose();
        }
    }

    @Override public void preRender(PoseStack stack, CustomDrillEntity drill, BakedGeoModel model,
            MultiBufferSource source, VertexConsumer buffer, boolean isReRender, float partialTick,
            int packedLight, int packedOverlay, int colour) {
        super.preRender(stack, drill, model, source, buffer, isReRender, partialTick,
                packedLight, packedOverlay, colour);
        stack.mulPose(Axis.YP.rotationDegrees(180.0F));
    }

    private static void renderFallback(CustomDrillEntity drill, PoseStack stack,
            MultiBufferSource buffers, int light, int overlay, Direction front) {
        var dispatcher = Minecraft.getInstance().getBlockRenderer();
        var layout = drill.layout();
        var controller = drill.getBlockState().setValue(CustomDrillBlocks.MODELED, false);
        var part = ModBlocks.CUSTOM_DRILL_PART.get().defaultBlockState();
        for (int x = 0; x < layout.width(); x++) for (int y = 0; y < layout.height(); y++) {
            for (int z = 0; z < layout.depth(); z++) {
                BlockPos delta = CustomDrillBlocks.cell(BlockPos.ZERO, front, x, y, z);
                stack.pushPose();
                try {
                    stack.translate(delta.getX(), delta.getY(), delta.getZ());
                    dispatcher.renderSingleBlock((x | y | z) == 0 ? controller : part,
                            stack, buffers, light, overlay);
                } finally {
                    stack.popPose();
                }
            }
        }
    }

    private static final class Model extends GeoModel<CustomDrillEntity> {
        @Override public ResourceLocation getModelResource(CustomDrillEntity drill) {
            return drill.appearance().model();
        }
        @Override public ResourceLocation getTextureResource(CustomDrillEntity drill) {
            return drill.appearance().texture();
        }
        @Override public ResourceLocation getAnimationResource(CustomDrillEntity drill) {
            var id = drill.appearance().animations();
            return id == null ? EMPTY_ANIMATION : id;
        }
    }
}
